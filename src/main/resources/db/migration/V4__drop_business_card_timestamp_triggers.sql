DROP TRIGGER IF EXISTS trg_business_facilities_updated ON business_facilities;
DROP TRIGGER IF EXISTS trg_card_accounts_updated ON card_accounts;
DROP TRIGGER IF EXISTS trg_cards_updated ON cards;

DROP FUNCTION IF EXISTS update_updated_at_column();
