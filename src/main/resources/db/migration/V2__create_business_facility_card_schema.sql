-- ============================================
-- V2__create_business_facility_card_schema.sql
-- Idempotent - safe to re-run
-- ============================================

-- Enable UUID extension (idempotent)
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- ============================================
-- 1. DROP DEPENDENCIES (in reverse order for clean re-runs)
-- ============================================

-- Drop triggers first (depend on tables and functions)
DROP TRIGGER IF EXISTS trg_business_facilities_updated ON business_facilities;
DROP TRIGGER IF EXISTS trg_card_accounts_updated ON card_accounts;
DROP TRIGGER IF EXISTS trg_cards_updated ON cards;

-- Drop function (after triggers that depend on it)
DROP FUNCTION IF EXISTS update_updated_at_column();

-- Drop indexes (depend on tables)
DROP INDEX IF EXISTS idx_card_status_history_changed_at;
DROP INDEX IF EXISTS idx_card_status_history_card;
DROP INDEX IF EXISTS idx_cards_expiry_active;
DROP INDEX IF EXISTS idx_cards_number;
DROP INDEX IF EXISTS idx_cards_status;
DROP INDEX IF EXISTS idx_cards_account;
DROP INDEX IF EXISTS idx_card_accounts_number;
DROP INDEX IF EXISTS idx_card_accounts_status;
DROP INDEX IF EXISTS idx_card_accounts_facility;
DROP INDEX IF EXISTS idx_business_facilities_status;

-- Drop tables with CASCADE to handle FK dependencies
DROP TABLE IF EXISTS card_status_history CASCADE;
DROP TABLE IF EXISTS cards CASCADE;
DROP TABLE IF EXISTS card_accounts CASCADE;
DROP TABLE IF EXISTS business_facilities CASCADE;

-- ============================================
-- 2. CREATE TABLES
-- ============================================

CREATE TABLE IF NOT EXISTS business_facilities (
                                                   facility_id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    external_facility_id VARCHAR(100) NOT NULL,
    business_name       VARCHAR(255) NOT NULL,
    registration_number VARCHAR(100),
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_business_facilities_external_id UNIQUE (external_facility_id),
    CONSTRAINT uq_business_facilities_reg_number UNIQUE (registration_number),
    CONSTRAINT chk_business_facilities_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED'))
    );

CREATE TABLE IF NOT EXISTS card_accounts (
                                             account_id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    account_number      VARCHAR(50) NOT NULL,
    facility_id         UUID NOT NULL,
    account_type        VARCHAR(30) NOT NULL DEFAULT 'STANDARD',
    credit_limit        DECIMAL(15,2),
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    opened_at           DATE NOT NULL DEFAULT CURRENT_DATE,
    closed_at           DATE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_card_accounts_number UNIQUE (account_number),
    CONSTRAINT fk_card_accounts_facility FOREIGN KEY (facility_id)
    REFERENCES business_facilities(facility_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_card_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED', 'PENDING')),
    CONSTRAINT chk_card_accounts_type CHECK (account_type IN ('STANDARD', 'PREMIUM', 'ENTERPRISE')),
    CONSTRAINT chk_card_accounts_credit_limit CHECK (credit_limit IS NULL OR credit_limit >= 0),
    CONSTRAINT chk_card_accounts_closed_after_opened CHECK (closed_at IS NULL OR closed_at >= opened_at)
    );

CREATE TABLE IF NOT EXISTS cards (
                                     card_id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    card_number         VARCHAR(50) NOT NULL,
    card_token          VARCHAR(100) NOT NULL,
    account_id          UUID NOT NULL,
    card_name           VARCHAR(100) NOT NULL DEFAULT 'Business Card',
    cardholder_name     VARCHAR(255),
    expiry_date         DATE NOT NULL,
    cvv_hash            VARCHAR(255),
    pin_hash            VARCHAR(255),
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    issue_date          DATE NOT NULL DEFAULT CURRENT_DATE,
    replacement_card_id UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_cards_number UNIQUE (card_number),
    CONSTRAINT uq_cards_token UNIQUE (card_token),
    CONSTRAINT fk_cards_account FOREIGN KEY (account_id)
    REFERENCES card_accounts(account_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_cards_replacement FOREIGN KEY (replacement_card_id)
    REFERENCES cards(card_id) ON DELETE SET NULL,
    CONSTRAINT chk_cards_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLOCKED', 'EXPIRED', 'LOST', 'STOLEN')),
    CONSTRAINT chk_cards_expiry_after_issue CHECK (expiry_date > issue_date)
    );

CREATE TABLE IF NOT EXISTS card_status_history (
                                                   history_id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    card_id             UUID NOT NULL,
    old_status          VARCHAR(20) NOT NULL,
    new_status          VARCHAR(20) NOT NULL,
    changed_by          VARCHAR(255),
    reason              TEXT,
    changed_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_card_status_history_card FOREIGN KEY (card_id)
    REFERENCES cards(card_id) ON DELETE CASCADE
    );

-- ============================================
-- 3. CREATE INDEXES
-- ============================================

CREATE INDEX IF NOT EXISTS idx_business_facilities_status ON business_facilities(status);

CREATE INDEX IF NOT EXISTS idx_card_accounts_facility ON card_accounts(facility_id);
CREATE INDEX IF NOT EXISTS idx_card_accounts_status ON card_accounts(status);
CREATE INDEX IF NOT EXISTS idx_card_accounts_number ON card_accounts(account_number);

CREATE INDEX IF NOT EXISTS idx_cards_account ON cards(account_id);
CREATE INDEX IF NOT EXISTS idx_cards_status ON cards(status);
CREATE INDEX IF NOT EXISTS idx_cards_number ON cards(card_number);
CREATE INDEX IF NOT EXISTS idx_cards_expiry_active ON cards(expiry_date) WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_card_status_history_card ON card_status_history(card_id);
CREATE INDEX IF NOT EXISTS idx_card_status_history_changed_at ON card_status_history(changed_at);

-- ============================================
-- 4. CREATE TRIGGER FUNCTION & TRIGGERS
-- ============================================

CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_trigger
        WHERE tgname = 'trg_business_facilities_updated'
    ) THEN
CREATE TRIGGER trg_business_facilities_updated
    BEFORE UPDATE ON business_facilities
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_trigger
        WHERE tgname = 'trg_card_accounts_updated'
    ) THEN
CREATE TRIGGER trg_card_accounts_updated
    BEFORE UPDATE ON card_accounts
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_trigger
        WHERE tgname = 'trg_cards_updated'
    ) THEN
CREATE TRIGGER trg_cards_updated
    BEFORE UPDATE ON cards
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
END IF;
END $$;

-- ============================================
-- 5. TABLE & COLUMN COMMENTS (Idempotent)
-- ============================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'business_facilities') THEN
        COMMENT ON TABLE business_facilities IS 'Business entities that manage card accounts';
        COMMENT ON COLUMN business_facilities.facility_id IS 'UUID primary key - maps to JPA @Id @GeneratedValue';
        COMMENT ON COLUMN business_facilities.external_facility_id IS 'Stable external identifier from upstream CSV';
        COMMENT ON COLUMN business_facilities.status IS 'ACTIVE, INACTIVE, SUSPENDED';
END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'card_accounts') THEN
        COMMENT ON TABLE card_accounts IS 'Card accounts belonging to a business facility';
        COMMENT ON COLUMN card_accounts.account_number IS 'Business-facing account number (unique but not PK)';
END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'cards') THEN
        COMMENT ON TABLE cards IS 'Physical or virtual cards linked to a card account';
        COMMENT ON COLUMN cards.card_token IS 'Tokenized form of the card number';
        COMMENT ON COLUMN cards.cvv_hash IS 'Hashed CVV - NEVER store plaintext';
        COMMENT ON COLUMN cards.pin_hash IS 'Hashed PIN - NEVER store plaintext';
END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'card_status_history') THEN
        COMMENT ON TABLE card_status_history IS 'Audit log for all card status changes';
END IF;
END $$;
