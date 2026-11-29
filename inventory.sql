CREATE TABLE IF NOT EXISTS inventory (
    ingredient_code INT NOT NULL,
    ingredient_name VARCHAR(100) NOT NULL,
    unit_measure VARCHAR(20) NOT NULL,
    category VARCHAR(30) NOT NULL,
    description VARCHAR(255) NULL,
    quantity_in_stock DECIMAL(10,3) NOT NULL DEFAULT 0.000,
    price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    expiry_date DATE NULL,
    branch_name VARCHAR(60) NOT NULL DEFAULT 'Main Branch',
    PRIMARY KEY (ingredient_code),
    CHECK (quantity_in_stock >= 0),
    CHECK (price >= 0)
);