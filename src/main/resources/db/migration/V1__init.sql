create table if not exists customer_record (
    business_key varchar(100) primary key,
    name varchar(255) not null,
    status varchar(50) not null,
    enriched_value varchar(255),
    deleted boolean not null default false,
    source_event_id varchar(100),
    source_type varchar(50) not null,
    correlation_id varchar(100),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists processing_audit (
    id bigserial primary key,
    event_id varchar(100),
    correlation_id varchar(100),
    action varchar(50) not null,
    outcome varchar(50) not null,
    details text,
    created_at timestamptz not null default now()
);

create table if not exists processing_error (
    id bigserial primary key,
    event_id varchar(100),
    correlation_id varchar(100),
    source_type varchar(50) not null,
    error_type varchar(100) not null,
    error_message text not null,
    payload text,
    created_at timestamptz not null default now()
);

create index if not exists idx_processing_error_created_at on processing_error(created_at desc);
create index if not exists idx_processing_audit_created_at on processing_audit(created_at desc);
