-- Run this inside your project database (the one named in db.url).
-- menu_item and inventory must already exist before this table is created.
-- The two foreign key columns must have the SAME type as the columns they point to.

CREATE TABLE IF NOT EXISTS menu_item_ingredient (
    menu_item_ingredient_code INT           NOT NULL,
    menu_item_code            INT           NOT NULL,
    ingredient_code           INT           NOT NULL,
    quantity_required         DECIMAL(10,3) NOT NULL,
    unit_of_measure           VARCHAR(20)   NOT NULL,
    PRIMARY KEY (menu_item_ingredient_code),
    UNIQUE (menu_item_code, ingredient_code),
    CHECK (quantity_required > 0),
    FOREIGN KEY (menu_item_code)  REFERENCES menu_item (menu_item_code),
    FOREIGN KEY (ingredient_code) REFERENCES inventory (ingredient_code)
);

-- ASSUMED columns of the other two tables (check with your groupmates):
--   menu_item (menu_item_code INT PK, name, ...)
--   inventory (ingredient_code INT PK, ingredient_name, unit_measure,
--              quantity_in_stock, expiry_date DATE, ...)
