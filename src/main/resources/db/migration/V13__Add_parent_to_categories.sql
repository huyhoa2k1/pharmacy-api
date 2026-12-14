ALTER TABLE categories ADD COLUMN IF NOT EXISTS parent_id INTEGER;

ALTER TABLE categories
    ADD CONSTRAINT fk_categories_parent
    FOREIGN KEY (parent_id) REFERENCES categories (id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_categories_parent_id ON categories (parent_id);
