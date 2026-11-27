package platform

import (
	"errors"
	"testing"
)

// TT-018 §12, CP1-03 (G1–G9): pure, table-driven checks of the fail-closed gate.

func gateStatus() *MigrationStatus {
	return &MigrationStatus{
		State:   StateManagedPending,
		Server:  ServerInfo{Database: "temantumbuh_demo", Port: "5432", Address: "127.0.0.1", Encoding: "UTF8"},
		Applied: []string{"0001_init"}, Pending: []string{"0002_x"},
		Data: DataHasData, DataTables: []string{"public.platform_settings"},
	}
}

func okInput() GateInput {
	return GateInput{ExpectDB: "temantumbuh_demo", ExpectPort: "5432", AppEnv: "development"}
}

func TestMigrationGate(t *testing.T) {
	type tc struct {
		name    string
		mutate  func(s *MigrationStatus, in *GateInput, confirm *string)
		allowed bool
		missing bool
	}
	cases := []tc{
		{"match with confirmation", func(s *MigrationStatus, in *GateInput, c *string) { *c = "temantumbuh_demo" }, true, false},
		{"database mismatch", func(s *MigrationStatus, in *GateInput, c *string) {
			in.ExpectDB = "temantumbuh_utf8"
			*c = "temantumbuh_utf8"
		}, false, false},
		{"port mismatch (5433)", func(s *MigrationStatus, in *GateInput, c *string) { in.ExpectPort = "5433"; *c = "temantumbuh_demo" }, false, false},
		{"missing -expect-db", func(s *MigrationStatus, in *GateInput, c *string) { in.ExpectDB = "" }, false, true},
		{"missing -expect-port", func(s *MigrationStatus, in *GateInput, c *string) { in.ExpectPort = "" }, false, true},
		{"APP_ENV empty", func(s *MigrationStatus, in *GateInput, c *string) { in.AppEnv = "" }, false, true},
		{"APP_ENV production always refused", func(s *MigrationStatus, in *GateInput, c *string) {
			in.AppEnv = "production"
			*c = "temantumbuh_demo"
		}, false, false},
		{"APP_ENV unknown", func(s *MigrationStatus, in *GateInput, c *string) { in.AppEnv = "prod"; *c = "temantumbuh_demo" }, false, false},
		{"non-local server", func(s *MigrationStatus, in *GateInput, c *string) {
			s.Server.Address = "10.0.0.5"
			*c = "temantumbuh_demo"
		}, false, false},
		{"socket address is local", func(s *MigrationStatus, in *GateInput, c *string) { s.Server.Address = ""; *c = "temantumbuh_demo" }, true, false},
		{"ipv6 loopback is local", func(s *MigrationStatus, in *GateInput, c *string) { s.Server.Address = "::1"; *c = "temantumbuh_demo" }, true, false},
		{"HAS_DATA without confirmation", func(s *MigrationStatus, in *GateInput, c *string) {}, false, false},
		{"HAS_DATA with wrong confirmation", func(s *MigrationStatus, in *GateInput, c *string) { *c = "temantumbuh_utf8" }, false, false},
		{"EMPTY needs no confirmation", func(s *MigrationStatus, in *GateInput, c *string) { s.Data, s.DataTables = DataEmpty, nil }, true, false},
		{"UNKNOWN data refused", func(s *MigrationStatus, in *GateInput, c *string) { s.Data = DataUnknown; *c = "temantumbuh_demo" }, false, false},
		{"MISMATCH refused", func(s *MigrationStatus, in *GateInput, c *string) { s.State = StateMismatch; *c = "temantumbuh_demo" }, false, false},
		{"FOREIGN refused", func(s *MigrationStatus, in *GateInput, c *string) { s.State = StateForeign; *c = "temantumbuh_demo" }, false, false},
		{"non-UTF8 refused", func(s *MigrationStatus, in *GateInput, c *string) {
			s.Server.Encoding = "WIN1252"
			*c = "temantumbuh_demo"
		}, false, false},
		{"NEW and EMPTY allowed", func(s *MigrationStatus, in *GateInput, c *string) {
			s.State, s.Applied, s.Data, s.DataTables = StateNew, nil, DataEmpty, nil
		}, true, false},
		{"MANAGED is up to date", func(s *MigrationStatus, in *GateInput, c *string) { s.State, s.Pending = StateManaged, nil }, true, false},
	}
	for _, c := range cases {
		s, in, confirm := gateStatus(), okInput(), ""
		c.mutate(s, &in, &confirm)
		d, err := CheckMigrationGate(s, in, confirm)
		if c.allowed {
			if err != nil || d == nil {
				t.Errorf("%s: refused: %v", c.name, err)
			}
			continue
		}
		var ge *GateError
		if !errors.As(err, &ge) {
			t.Errorf("%s: want GateError, got %v", c.name, err)
			continue
		}
		if ge.Missing != c.missing {
			t.Errorf("%s: missing=%v want %v (%s)", c.name, ge.Missing, c.missing, ge.Reason)
		}
	}
}

func TestMigrationGateDecision(t *testing.T) {
	s := gateStatus()
	d, err := CheckMigrationGate(s, okInput(), "temantumbuh_demo")
	if err != nil || d.UpToDate || len(d.Pending) != 1 || d.Pending[0] != "0002_x" {
		t.Fatalf("decision: %+v %v", d, err)
	}
	s.State, s.Pending = StateManaged, nil
	if d, err := CheckMigrationGate(s, okInput(), ""); err != nil || !d.UpToDate {
		t.Fatalf("managed: %+v %v", d, err)
	}
}

func TestCheckServeSchemaOnlyManaged(t *testing.T) {
	for _, st := range []SchemaState{StateNew, StateManagedPending, StateMismatch, StateForeign} {
		if CheckServeSchema(&MigrationStatus{State: st}) == nil {
			t.Errorf("%s served", st)
		}
	}
	if err := CheckServeSchema(&MigrationStatus{State: StateManaged}); err != nil {
		t.Errorf("MANAGED refused: %v", err)
	}
}

// F1-02 (A2): the demo seed accepts only temantumbuh_demo with APP_ENV=development.
func TestCheckDemoInput(t *testing.T) {
	ok := GateInput{ExpectDB: DemoDatabase, ExpectPort: "5432", AppEnv: "development"}
	if err := CheckDemoInput(ok); err != nil {
		t.Fatalf("valid demo input refused: %v", err)
	}
	for _, c := range []GateInput{
		{ExpectDB: "temantumbuh_utf8", ExpectPort: "5432", AppEnv: "development"},
		{ExpectDB: "temantumbuh", ExpectPort: "5432", AppEnv: "development"},
		{ExpectDB: "temantumbuh_dev_utf8", ExpectPort: "5432", AppEnv: "development"},
		{ExpectDB: DemoDatabase, ExpectPort: "5432", AppEnv: "test"},
		{ExpectDB: DemoDatabase, ExpectPort: "5432", AppEnv: "production"},
		{ExpectDB: DemoDatabase, ExpectPort: "", AppEnv: "development"},
		{ExpectDB: DemoDatabase, ExpectPort: "5432", AppEnv: ""},
	} {
		if CheckDemoInput(c) == nil {
			t.Errorf("accepted %+v", c)
		}
	}
}

// C1: CheckCompat requires MANAGED and UTF8.
func TestCheckCompat(t *testing.T) {
	if err := CheckCompat(&MigrationStatus{State: StateManaged, Server: ServerInfo{Encoding: "UTF8"}}); err != nil {
		t.Fatalf("MANAGED UTF8 refused: %v", err)
	}
	for _, s := range []*MigrationStatus{
		{State: StateManaged, Server: ServerInfo{Encoding: "WIN1252"}},
		{State: StateManaged, Server: ServerInfo{Encoding: "LATIN1"}},
		{State: StateNew, Server: ServerInfo{Encoding: "UTF8"}},
		{State: StateManagedPending, Server: ServerInfo{Encoding: "UTF8"}},
	} {
		if CheckCompat(s) == nil {
			t.Errorf("accepted %+v", s)
		}
	}
}

// A4: non-table objects alone make a database FOREIGN, never NEW.
func TestClassifyObjects(t *testing.T) {
	emb := []string{"0001_a"}
	for _, c := range []struct {
		name   string
		ledger bool
		obj    []string
		want   SchemaState
	}{
		{"schema only", false, []string{"schema extra"}, StateForeign},
		{"view only", true, []string{"view public.v"}, StateForeign},
		{"extension only", false, []string{"extension pg_trgm"}, StateForeign},
		{"nothing", true, nil, StateNew},
	} {
		s := &MigrationStatus{Embedded: emb, HasLedger: c.ledger, Objects: c.obj}
		classify(s)
		if s.State != c.want {
			t.Errorf("%s: %s want %s", c.name, s.State, c.want)
		}
	}
}

func TestClassify(t *testing.T) {
	emb := []string{"0001_a", "0002_b", "0003_c"}
	cases := []struct {
		name    string
		ledger  bool
		applied []string
		tables  []string
		want    SchemaState
	}{
		{"empty db", false, nil, nil, StateNew},
		{"empty ledger only", true, nil, nil, StateNew},
		{"tables no ledger", false, nil, []string{"public.users"}, StateForeign},
		{"tables empty ledger", true, nil, []string{"public.users"}, StateForeign},
		{"prefix", true, []string{"0001_a"}, []string{"public.users"}, StateManagedPending},
		{"all", true, emb, []string{"public.users"}, StateManaged},
		{"gap", true, []string{"0001_a", "0003_c"}, []string{"public.users"}, StateMismatch},
		{"unknown", true, []string{"0001_a", "0009_z"}, []string{"public.users"}, StateMismatch},
	}
	for _, c := range cases {
		s := &MigrationStatus{Embedded: emb, HasLedger: c.ledger, Applied: c.applied, AppTables: c.tables}
		classify(s)
		if s.State != c.want {
			t.Errorf("%s: %s want %s", c.name, s.State, c.want)
		}
	}
}
