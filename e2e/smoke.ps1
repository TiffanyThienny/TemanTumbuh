# Live smoke test against a running TemanTumbuh stack (API + Next.js BFF). Windows PowerShell 5.1+.
# Usage: powershell -File e2e/smoke.ps1 -Api http://127.0.0.1:8080 -Web http://localhost:3000
# Requires (ADR 0015, docs/setup/local-development.md): an API running on the demo database temantumbuh_demo,
#           seeded with `seed reference`, `seed admin` (password via SEED_PASSWORD) and `seed demo`
#           (demo seed only ever writes to temantumbuh_demo). The logins below expect SEED_PASSWORD=Admin12345 for
#           admin@temantumbuh.local and SEED_PASSWORD=Demo12345 for the demo accounts (test-only values for the demo database).
#           Payments need Midtrans Sandbox keys (otherwise 503 is expected).
param(
  [string]$Api = "http://127.0.0.1:8080",
  [string]$Web = "http://localhost:3000"
)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http
$results = New-Object System.Collections.Generic.List[object]

# Manual cookie jar: `next start` issues Secure cookies; browsers accept them on http://localhost,
# but .NET's CookieContainer drops Secure cookies over plain http, so cookies are tracked here.
function New-Client {
  $h = New-Object System.Net.Http.HttpClientHandler
  $h.AllowAutoRedirect = $false
  $h.UseCookies = $false
  $c = New-Object System.Net.Http.HttpClient($h)
  [pscustomobject]@{ Http = $c; Jar = @{}; Raw = @{} }
}

$anon = New-Client

function Send($client, $req) {
  if ($client.Jar.Count -gt 0) {
    [void]$req.Headers.TryAddWithoutValidation("Cookie", (($client.Jar.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join "; "))
  }
  $res = $client.Http.SendAsync($req).GetAwaiter().GetResult()
  $sc = $null
  if ($res.Headers.TryGetValues("Set-Cookie", [ref]$sc)) {
    foreach ($line in $sc) {
      $pair = ($line -split ";")[0]; $k, $v = $pair -split "=", 2
      $client.Raw[$k] = $line
      if ($v -eq "" -or $line -match "(?i)max-age=0|expires=Thu, 01 Jan 1970") { $client.Jar.Remove($k) } else { $client.Jar[$k] = $v }
    }
  }
  $res
}

function Call($client, $method, $url, $body = $null, $token = $null, $headers = @{}) {
  $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::new($method), $url)
  if ($token) { $req.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", $token) }
  foreach ($k in $headers.Keys) { [void]$req.Headers.TryAddWithoutValidation($k, $headers[$k]) }
  if ($body -ne $null) {
    $req.Content = New-Object System.Net.Http.StringContent(($body | ConvertTo-Json -Depth 8 -Compress), [Text.Encoding]::UTF8, "application/json")
  }
  $res = Send $client $req
  $raw = $res.Content.ReadAsStringAsync().GetAwaiter().GetResult()
  $json = $null; try { $json = $raw | ConvertFrom-Json } catch {}
  $loc = $null; if ($res.Headers.Location) { $loc = $res.Headers.Location.ToString() }
  [pscustomobject]@{ Code = [int]$res.StatusCode; Json = $json; Location = $loc; Raw = $raw }
}

function Upload($client, $url, $origin, $kind, $bytes, $name, $mime) {
  $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::Post, $url)
  [void]$req.Headers.TryAddWithoutValidation("Origin", $origin)
  $form = New-Object System.Net.Http.MultipartFormDataContent
  $form.Add((New-Object System.Net.Http.StringContent($kind)), "kind")
  $file = New-Object System.Net.Http.ByteArrayContent(, $bytes)
  $file.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse($mime)
  $form.Add($file, "file", $name)
  $req.Content = $form
  [int](Send $client $req).StatusCode
}

function Check($name, $cond, $detail = "") {
  $results.Add([pscustomobject]@{ Check = $name; Result = $(if ($cond) { "PASS" } else { "FAIL" }); Detail = $detail })
}

$stamp = Get-Date -Format "HHmmssfff"
$origin = @{ Origin = $Web }

# ---- API (as Android uses it) ----
$r = Call $anon GET "$Api/api/v1/health/ready"
Check "API ready" ($r.Code -eq 200 -and $r.Json.postgres -eq "up") ("postgres=$($r.Json.postgres) redis=$($r.Json.redis) mongo=$($r.Json.mongo) midtrans=$($r.Json.midtrans) fcm=$($r.Json.fcm)")

$email = "ortu.$stamp@smoke.local"
$r = Call $anon POST "$Api/api/v1/auth/register/parent" @{ name = "Ortu Smoke"; email = $email; password = "secret123" }
Check "Parent register" ($r.Code -eq 201) "$($r.Code)"
$parent = $r.Json.data.tokens.access_token

$r = Call $anon GET "$Api/api/v1/learning/contents?category=NUMBER"
$one = $r.Json.data | Where-Object { $_.key -eq "1" }
Check "Learning content (numbers)" ($r.Code -eq 200 -and $one.audio_text_id -eq "Satu gajah!") "items=$($r.Json.data.Count) audio='$($one.audio_text_id)'"
$r2 = Call $anon GET "$Api/api/v1/learning/contents?category=NUMBER"
$ready = Call $anon GET "$Api/api/v1/health/ready"
Check "Redis cache hit on repeat read" ($ready.Json.cache_stats.hits -ge 1) "hits=$($ready.Json.cache_stats.hits) misses=$($ready.Json.cache_stats.misses)"

$r = Call $anon POST "$Api/api/v1/simulation/gesture" @{ selected_label = "3" } $parent
Check "Gesture simulation labelled SIMULATED" ($r.Code -eq 200 -and $r.Json.data.mode -eq "SIMULATED" -and $r.Json.data.finger_count -eq 3) "mode=$($r.Json.data.mode) disclaimer='$($r.Json.data.disclaimer)'"
$r = Call $anon GET "$Api/api/v1/teacher/dashboard" $null $parent
Check "Parent blocked from teacher API" ($r.Code -eq 403) "$($r.Code)"
$r = Call $anon POST "$Api/api/v1/learning/sessions" @{ category_code = "NUMBER" } $parent
Check "Learning session (MongoDB) reports honest status" ($r.Code -eq 201 -or $r.Code -eq 503) "$($r.Code) (503 expected without MONGO_URI)"

# ---- Teacher via the web BFF ----
$t = New-Client
$r = Call $t POST "$Web/api/auth/login" @{ email = "guru.demo@temantumbuh.local"; password = "Demo12345" } $null $origin
$names = ($t.Jar.Keys) -join ","
Check "BFF login sets cookies, no token in body" ($r.Code -eq 200 -and $names -match "tt_access" -and $r.Raw -notmatch "access_token") "status=$($r.Code) cookies=$names"
$flags = $t.Raw["tt_access"]
Check "Access cookie is HttpOnly + SameSite (+Secure in production)" ($flags -match "(?i)httponly" -and $flags -match "(?i)samesite=lax") (($flags -split ";" | Select-Object -Skip 1) -join ";")
$r = Call $t GET "$Web/api/proxy/teacher/dashboard"
Check "BFF proxy -> teacher dashboard" ($r.Code -eq 200 -and ($r.Json.data.PSObject.Properties.Name -contains "published_materials")) "$($r.Code)"
$r = Call $t GET "$Web/teacher/dashboard"
Check "Teacher page renders" ($r.Code -eq 200) "$($r.Code)"
$r = Call $t GET "$Web/admin/dashboard"
Check "Teacher redirected away from /admin" (($r.Code -in 302, 303, 307, 308) -and $r.Location -notmatch "^/admin|/admin/") "$($r.Code) -> $($r.Location)"
$r = Call $anon GET "$Web/teacher/dashboard"
Check "Anonymous redirected to /login" (($r.Code -in 302, 303, 307, 308) -and $r.Location -match "/login") "$($r.Code) -> $($r.Location)"
$r = Call $t GET "$Web/api/proxy/admin/users"
Check "Backend rejects teacher on admin API (via proxy)" ($r.Code -eq 403) "$($r.Code)"
$r = Call $t GET "$Web/api/proxy/auth/refresh"
Check "Proxy blocks auth/* paths" ($r.Code -eq 404) "$($r.Code)"
$r = Call $t POST "$Web/api/proxy/teacher/materials" @{ title = "x" } $null @{ Origin = "https://evil.example" }
Check "Cross-site POST through proxy rejected" ($r.Code -eq 403) "$($r.Code)"

# Teacher creates and uploads; Admin approves; Parent sees it.
$cats = Call $anon GET "$Api/api/v1/categories?type=MARKETPLACE"
$cat = $cats.Json.data[0].id
$r = Call $t POST "$Web/api/proxy/teacher/materials" @{ title = "Lembar Angka $stamp"; description = "smoke"; category_id = $cat; language = "id"; material_type = "PDF"; price = 15000; subscription_eligible = $false } $null $origin
$mid = $r.Json.data.id
Check "Teacher creates material (DRAFT)" ($r.Code -eq 201 -and $r.Json.data.status -eq "DRAFT") "$($r.Code)"
$pdf = [Text.Encoding]::ASCII.GetBytes("%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF`n")
$code = Upload $t "$Web/api/proxy/teacher/materials/$mid/files" $Web "MAIN" $pdf "materi.pdf" "application/pdf"
Check "Upload MAIN file through BFF" ($code -eq 200) "$code"
$fake = [Text.Encoding]::ASCII.GetBytes("MZ this is not a pdf")
$code = Upload $t "$Web/api/proxy/teacher/materials/$mid/files" $Web "MAIN" $fake "evil.pdf" "application/pdf"
Check "Disguised executable rejected (415)" ($code -eq 415) "$code"
$r = Call $t POST "$Web/api/proxy/teacher/materials/$mid/submit" @{} $null $origin
Check "Submit for moderation" ($r.Code -eq 200) "$($r.Code)"
$r = Call $anon GET "$Api/api/v1/materials/$mid"
Check "Pending material not public" ($r.Code -eq 404) "$($r.Code)"

$a = New-Client
$r = Call $a POST "$Web/api/auth/login" @{ email = "admin@temantumbuh.local"; password = "Admin12345" } $null $origin
Check "Admin BFF login" ($r.Code -eq 200) "$($r.Code)"
$r = Call $a POST "$Web/api/proxy/admin/materials/$mid/approve" @{} $null $origin
Check "Admin approves material" ($r.Code -eq 200 -and $r.Json.data.material.status -eq "APPROVED") "$($r.Code)"
$r = Call $a GET "$Web/admin/materials/$mid"
Check "Admin material page renders" ($r.Code -eq 200) "$($r.Code)"
$r = Call $anon GET "$Api/api/v1/materials?q=$stamp" $null $parent
$item = $r.Json.data | Where-Object { $_.id -eq $mid }
Check "Approved material in marketplace, access computed per parent" ($item -ne $null -and $item.access.owned -eq $false -and $item.access.can_download -eq $false) "found=$($item -ne $null)"
$r = Call $anon GET "$Api/api/v1/materials/$mid/download" $null $parent
Check "Parent cannot download unpaid material" ($r.Code -eq 403) "$($r.Code)"
$r = Call $anon POST "$Api/api/v1/orders" @{ type = "MATERIAL"; material_id = $mid } $parent
Check "Checkout honest about Midtrans configuration" ($r.Code -eq 201 -or ($r.Code -eq 503 -and $r.Json.error.code -eq "PAYMENT_NOT_CONFIGURED")) "$($r.Code) $($r.Json.error.code)"
$r = Call $t GET "$Web/api/proxy/notifications/unread-count"
Check "Teacher notification persisted (material approved)" ($r.Code -eq 200 -and $r.Json.data.count -ge 1) "count=$($r.Json.data.count)"
$r = Call $a GET "$Web/api/proxy/admin/integrations"
Check "Integrations status endpoint (no keys exposed)" ($r.Code -eq 200 -and $r.Raw -notmatch "Mid-server") ("midtrans=$($r.Json.data.midtrans.configured) fcm=$($r.Json.data.fcm.configured)")
$r = Call $a GET "$Web/api/proxy/admin/audit-logs?action=MATERIAL"
Check "Moderation audited" ($r.Code -eq 200 -and $r.Json.meta.total -ge 1) "total=$($r.Json.meta.total)"

# Logout clears session.
$r = Call $t POST "$Web/api/auth/logout" @{} $null $origin
$r2 = Call $t GET "$Web/api/proxy/teacher/dashboard"
Check "Logout ends the session" ($r2.Code -eq 401) "$($r.Code) then $($r2.Code)"

$results | Format-Table -AutoSize | Out-String -Width 220
$failed = ($results | Where-Object Result -eq "FAIL").Count
"TOTAL: $($results.Count)  PASS: $($results.Count - $failed)  FAIL: $failed"
if ($failed -gt 0) { exit 1 }
