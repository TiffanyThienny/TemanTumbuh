-- TemanTumbuh initial schema. Owner: temantumbuh-database.
-- The child is never a user: there is no child/kid/profile table by design.

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- ---------- Accounts ----------
CREATE TABLE users (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name           text NOT NULL CHECK (char_length(name) BETWEEN 2 AND 100),
    email          text NOT NULL,
    password_hash  text NOT NULL,
    phone          text,
    role           text NOT NULL CHECK (role IN ('PARENT','TEACHER','ADMIN')),
    status         text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')),
    language       text NOT NULL DEFAULT 'id' CHECK (language IN ('id','en')),
    token_version  integer NOT NULL DEFAULT 0,
    suspended_reason text,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));
CREATE INDEX users_role_status_idx ON users (role, status);

CREATE TABLE refresh_tokens (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    family_id   uuid NOT NULL,
    token_hash  bytea NOT NULL UNIQUE,
    expires_at  timestamptz NOT NULL,
    revoked_at  timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);

CREATE TABLE teacher_profiles (
    user_id             uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    bio                 text NOT NULL DEFAULT '',
    expertise           text[] NOT NULL DEFAULT '{}',
    languages           text[] NOT NULL DEFAULT '{}',
    qualifications      text NOT NULL DEFAULT '',
    photo_key           text,
    verification_status text NOT NULL DEFAULT 'PENDING' CHECK (verification_status IN ('PENDING','VERIFIED','REJECTED')),
    verified_at         timestamptz,
    verified_by         uuid REFERENCES users(id),
    rejection_reason    text,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CHECK (verification_status <> 'VERIFIED' OR (verified_at IS NOT NULL AND verified_by IS NOT NULL))
);
CREATE INDEX teacher_profiles_status_idx ON teacher_profiles (verification_status);

CREATE TABLE teacher_verifications (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    note          text NOT NULL DEFAULT '',
    document_key  text,
    document_mime text,
    status        text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','VERIFIED','REJECTED')),
    reviewed_by   uuid REFERENCES users(id),
    reviewed_at   timestamptz,
    reason        text,
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX teacher_verifications_teacher_idx ON teacher_verifications (teacher_id, created_at DESC);

-- ---------- Catalog ----------
CREATE TABLE categories (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type        text NOT NULL CHECK (type IN ('MARKETPLACE','LEARNING')),
    code        text,
    name        text NOT NULL,
    slug        text NOT NULL,
    sort_order  integer NOT NULL DEFAULT 0,
    is_active   boolean NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (type, slug)
);
CREATE UNIQUE INDEX categories_type_code_uq ON categories (type, code) WHERE code IS NOT NULL;

CREATE TABLE learning_contents (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    category_id   uuid NOT NULL REFERENCES categories(id),
    key           text NOT NULL,
    display       text NOT NULL,
    quantity      integer CHECK (quantity IS NULL OR quantity BETWEEN 0 AND 100),
    emoji         text NOT NULL DEFAULT '',
    image_url     text,
    word_id       text NOT NULL DEFAULT '',
    word_en       text NOT NULL DEFAULT '',
    sentence_id   text NOT NULL DEFAULT '',
    sentence_en   text NOT NULL DEFAULT '',
    audio_text_id text NOT NULL DEFAULT '',
    audio_text_en text NOT NULL DEFAULT '',
    sort_order    integer NOT NULL DEFAULT 0,
    is_active     boolean NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (category_id, key)
);

CREATE TABLE simulation_labels (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    kind                text NOT NULL CHECK (kind IN ('GESTURE','OBJECT')),
    label               text NOT NULL,
    learning_content_id uuid REFERENCES learning_contents(id) ON DELETE SET NULL,
    is_active           boolean NOT NULL DEFAULT true,
    created_at          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (kind, label)
);

CREATE TABLE materials (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id            uuid NOT NULL REFERENCES users(id),
    category_id           uuid NOT NULL REFERENCES categories(id),
    title                 text NOT NULL CHECK (char_length(title) BETWEEN 3 AND 150),
    description           text NOT NULL DEFAULT '',
    language              text NOT NULL CHECK (language IN ('id','en')),
    material_type         text NOT NULL CHECK (material_type IN ('PDF','VIDEO','AUDIO','IMAGE','WORKSHEET')),
    price                 bigint NOT NULL CHECK (price BETWEEN 0 AND 10000000),
    subscription_eligible boolean NOT NULL DEFAULT false,
    status                text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING','APPROVED','REJECTED','UNPUBLISHED')),
    featured              boolean NOT NULL DEFAULT false,
    rejection_reason      text,
    sales_count           integer NOT NULL DEFAULT 0,
    published_at          timestamptz,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX materials_teacher_idx ON materials (teacher_id, status);
CREATE INDEX materials_public_idx ON materials (status, category_id, created_at DESC);
CREATE INDEX materials_title_idx ON materials (lower(title));

CREATE TABLE material_files (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    material_id   uuid NOT NULL REFERENCES materials(id) ON DELETE CASCADE,
    kind          text NOT NULL CHECK (kind IN ('MAIN','PREVIEW','COVER')),
    storage_key   text NOT NULL,
    original_name text NOT NULL,
    mime_type     text NOT NULL,
    size_bytes    bigint NOT NULL CHECK (size_bytes > 0),
    created_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (material_id, kind)
);

CREATE TABLE moderation_records (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    material_id  uuid NOT NULL REFERENCES materials(id) ON DELETE CASCADE,
    actor_id     uuid NOT NULL REFERENCES users(id),
    action       text NOT NULL,
    from_status  text NOT NULL,
    to_status    text NOT NULL,
    reason       text,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX moderation_records_material_idx ON moderation_records (material_id, created_at);

CREATE TABLE subscription_plans (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name          text NOT NULL,
    description   text NOT NULL DEFAULT '',
    price         bigint NOT NULL CHECK (price > 0),
    duration_days integer NOT NULL CHECK (duration_days BETWEEN 1 AND 730),
    benefits      text[] NOT NULL DEFAULT '{}',
    is_active     boolean NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

-- ---------- Consultations ----------
CREATE TABLE consultation_services (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id       uuid NOT NULL REFERENCES users(id),
    title            text NOT NULL CHECK (char_length(title) BETWEEN 3 AND 150),
    description      text NOT NULL DEFAULT '',
    duration_minutes integer NOT NULL CHECK (duration_minutes BETWEEN 15 AND 180),
    price            bigint NOT NULL CHECK (price BETWEEN 1000 AND 10000000),
    is_active        boolean NOT NULL DEFAULT true,
    is_suspended     boolean NOT NULL DEFAULT false,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX consultation_services_teacher_idx ON consultation_services (teacher_id);

CREATE TABLE teacher_availability (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id  uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    weekday     smallint NOT NULL CHECK (weekday BETWEEN 0 AND 6),
    start_time  time NOT NULL,
    end_time    time NOT NULL,
    CHECK (end_time > start_time)
);
CREATE INDEX teacher_availability_teacher_idx ON teacher_availability (teacher_id, weekday);

-- ---------- Commerce ----------
CREATE TABLE orders (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_code    text NOT NULL UNIQUE CHECK (char_length(order_code) <= 50),
    parent_id     uuid NOT NULL REFERENCES users(id),
    type          text NOT NULL CHECK (type IN ('MATERIAL','SUBSCRIPTION','CONSULTATION')),
    status        text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PAID','FAILED','EXPIRED','CANCELLED','REFUNDED')),
    total_amount  bigint NOT NULL CHECK (total_amount > 0),
    currency      text NOT NULL DEFAULT 'IDR',
    expires_at    timestamptz NOT NULL,
    paid_at       timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX orders_parent_idx ON orders (parent_id, created_at DESC);
CREATE INDEX orders_status_idx ON orders (status, created_at);

CREATE TABLE consultation_bookings (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    service_id       uuid NOT NULL REFERENCES consultation_services(id),
    teacher_id       uuid NOT NULL REFERENCES users(id),
    parent_id        uuid NOT NULL REFERENCES users(id),
    start_at         timestamptz NOT NULL,
    end_at           timestamptz NOT NULL,
    price            bigint NOT NULL CHECK (price > 0),
    status           text NOT NULL DEFAULT 'PENDING_PAYMENT' CHECK (status IN
                     ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED','REJECTED','CANCELLED','COMPLETED','NO_SHOW','EXPIRED')),
    topic_note       text NOT NULL DEFAULT '' CHECK (char_length(topic_note) <= 500),
    meeting_url      text,
    teacher_notes    text,
    cancel_reason    text,
    hold_expires_at  timestamptz,
    reminder_sent_at timestamptz,
    order_id         uuid REFERENCES orders(id),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    CHECK (end_at > start_at),
    -- Database-level double-booking prevention: active bookings of one teacher may not overlap.
    CONSTRAINT bookings_no_overlap EXCLUDE USING gist (
        teacher_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status IN ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED'))
);
CREATE INDEX bookings_parent_idx ON consultation_bookings (parent_id, start_at DESC);
CREATE INDEX bookings_teacher_idx ON consultation_bookings (teacher_id, start_at);
CREATE INDEX bookings_hold_idx ON consultation_bookings (hold_expires_at) WHERE status = 'PENDING_PAYMENT';

CREATE TABLE order_items (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id    uuid NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    item_type   text NOT NULL CHECK (item_type IN ('MATERIAL','SUBSCRIPTION','CONSULTATION')),
    title       text NOT NULL,
    unit_price  bigint NOT NULL CHECK (unit_price > 0),
    quantity    integer NOT NULL DEFAULT 1 CHECK (quantity = 1),
    material_id uuid REFERENCES materials(id),
    plan_id     uuid REFERENCES subscription_plans(id),
    booking_id  uuid REFERENCES consultation_bookings(id),
    teacher_id  uuid REFERENCES users(id),
    CHECK (num_nonnulls(material_id, plan_id, booking_id) = 1)
);
CREATE INDEX order_items_order_idx ON order_items (order_id);
CREATE INDEX order_items_material_idx ON order_items (material_id);
CREATE INDEX order_items_booking_idx ON order_items (booking_id);

CREATE TABLE payments (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id        uuid NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    provider        text NOT NULL DEFAULT 'MIDTRANS',
    status          text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PAID','FAILED','EXPIRED','CANCELLED','REFUNDED')),
    gross_amount    bigint NOT NULL CHECK (gross_amount > 0),
    snap_token      text,
    redirect_url    text,
    provider_txn_id text,
    payment_type    text,
    provider_status text,
    fraud_status    text,
    paid_at         timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX payments_status_idx ON payments (status, created_at);

CREATE TABLE payment_events (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id         uuid NOT NULL REFERENCES payments(id) ON DELETE CASCADE,
    source             text NOT NULL CHECK (source IN ('WEBHOOK','STATUS_CHECK','CREATE','CANCEL')),
    transaction_status text,
    fraud_status       text,
    status_code        text,
    resulting_status   text NOT NULL,
    applied            boolean NOT NULL,
    dedupe_key         text NOT NULL UNIQUE,
    payload            jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at         timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX payment_events_payment_idx ON payment_events (payment_id, created_at);

CREATE TABLE entitlements (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id    uuid NOT NULL REFERENCES users(id),
    material_id  uuid NOT NULL REFERENCES materials(id),
    order_id     uuid NOT NULL REFERENCES orders(id),
    granted_at   timestamptz NOT NULL DEFAULT now(),
    revoked_at   timestamptz,
    UNIQUE (parent_id, material_id)
);

CREATE TABLE subscriptions (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id   uuid NOT NULL REFERENCES users(id),
    plan_id     uuid NOT NULL REFERENCES subscription_plans(id),
    order_id    uuid NOT NULL UNIQUE REFERENCES orders(id),
    status      text NOT NULL CHECK (status IN ('ACTIVE','EXPIRED','CANCELLED')),
    starts_at   timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL,
    reminder_sent_at timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at)
);
CREATE INDEX subscriptions_parent_idx ON subscriptions (parent_id, status, ends_at);

CREATE TABLE refunds (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id     uuid NOT NULL REFERENCES orders(id),
    requested_by uuid REFERENCES users(id),
    reason       text NOT NULL,
    status       text NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED','APPROVED','REJECTED','COMPLETED')),
    amount       bigint NOT NULL CHECK (amount > 0),
    reviewed_by  uuid REFERENCES users(id),
    reviewed_at  timestamptz,
    review_note  text,
    completed_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX refunds_open_uq ON refunds (order_id) WHERE status IN ('REQUESTED','APPROVED','COMPLETED');

CREATE TABLE payouts (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id   uuid NOT NULL REFERENCES users(id),
    amount       bigint NOT NULL CHECK (amount > 0),
    status       text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PROCESSED_SIMULATED','REJECTED')),
    note         text,
    created_by   uuid NOT NULL REFERENCES users(id),
    processed_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX payouts_teacher_idx ON payouts (teacher_id, created_at DESC);

CREATE TABLE commissions (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id          uuid NOT NULL UNIQUE REFERENCES orders(id),
    teacher_id        uuid NOT NULL REFERENCES users(id),
    source_type       text NOT NULL CHECK (source_type IN ('MATERIAL','CONSULTATION')),
    title             text NOT NULL,
    gross_amount      bigint NOT NULL CHECK (gross_amount > 0),
    rate_bps          integer NOT NULL CHECK (rate_bps BETWEEN 0 AND 10000),
    commission_amount bigint NOT NULL CHECK (commission_amount >= 0),
    net_amount        bigint NOT NULL CHECK (net_amount >= 0),
    status            text NOT NULL CHECK (status IN ('PENDING','EARNED','PAID_OUT','VOID')),
    payout_id         uuid REFERENCES payouts(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CHECK (commission_amount + net_amount = gross_amount)
);
CREATE INDEX commissions_teacher_idx ON commissions (teacher_id, status, created_at DESC);

CREATE TABLE reviews (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id  uuid NOT NULL UNIQUE REFERENCES consultation_bookings(id),
    parent_id   uuid NOT NULL REFERENCES users(id),
    teacher_id  uuid NOT NULL REFERENCES users(id),
    rating      smallint NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment     text NOT NULL DEFAULT '' CHECK (char_length(comment) <= 1000),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX reviews_teacher_idx ON reviews (teacher_id, created_at DESC);

-- ---------- Notifications ----------
CREATE TABLE notifications (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        text NOT NULL,
    category    text NOT NULL CHECK (category IN ('PAYMENT','CONSULTATION','MATERIAL','ACCOUNT','EARNINGS','ADMIN','ANNOUNCEMENT')),
    title       text NOT NULL,
    body        text NOT NULL,
    deep_link   text NOT NULL DEFAULT '',
    data        jsonb NOT NULL DEFAULT '{}'::jsonb,
    dedupe_key  text NOT NULL,
    read_at     timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, dedupe_key)
);
CREATE INDEX notifications_user_idx ON notifications (user_id, created_at DESC);
CREATE INDEX notifications_unread_idx ON notifications (user_id) WHERE read_at IS NULL;

CREATE TABLE notification_outbox (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    notification_id  uuid NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
    channel          text NOT NULL CHECK (channel IN ('PUSH','EMAIL')),
    status           text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','SKIPPED')),
    attempts         integer NOT NULL DEFAULT 0,
    next_attempt_at  timestamptz NOT NULL DEFAULT now(),
    last_error       text,
    sent_count       integer NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (notification_id, channel)
);
CREATE INDEX notification_outbox_due_idx ON notification_outbox (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE notification_preferences (
    user_id       uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category      text NOT NULL CHECK (category IN ('PAYMENT','CONSULTATION','MATERIAL','ACCOUNT','EARNINGS','ADMIN','ANNOUNCEMENT')),
    push_enabled  boolean NOT NULL DEFAULT true,
    email_enabled boolean NOT NULL DEFAULT false,
    PRIMARY KEY (user_id, category)
);

CREATE TABLE device_tokens (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token        text NOT NULL UNIQUE,
    platform     text NOT NULL CHECK (platform IN ('ANDROID')),
    last_seen_at timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX device_tokens_user_idx ON device_tokens (user_id);

-- ---------- Admin ----------
CREATE TABLE user_reports (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id  uuid NOT NULL REFERENCES users(id),
    target_type  text NOT NULL CHECK (target_type IN ('MATERIAL','BOOKING','USER','SIMULATION')),
    target_id    uuid,
    reason       text NOT NULL CHECK (char_length(reason) BETWEEN 5 AND 1000),
    status       text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','RESOLVED','DISMISSED')),
    resolution   text,
    resolved_by  uuid REFERENCES users(id),
    resolved_at  timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX user_reports_status_idx ON user_reports (status, created_at DESC);

CREATE TABLE administrative_audit_logs (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id     uuid REFERENCES users(id),
    action       text NOT NULL,
    target_type  text NOT NULL,
    target_id    text,
    details      jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_logs_created_idx ON administrative_audit_logs (created_at DESC);
CREATE INDEX audit_logs_actor_idx ON administrative_audit_logs (actor_id, created_at DESC);

CREATE TABLE platform_settings (
    key         text PRIMARY KEY,
    value       jsonb NOT NULL,
    updated_by  uuid REFERENCES users(id),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
INSERT INTO platform_settings (key, value) VALUES
    ('commission_rate_bps', '2000'),
    ('booking_hold_minutes', '30'),
    ('gesture_simulation_enabled', 'true'),
    ('object_simulation_enabled', 'true');
