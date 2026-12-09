-- VJ Agency Distribution ERP - Cloudflare D1 (SQLite) Schema
-- Run via: wrangler d1 execute vj-agency-db --file=./cloudflare/schema.sql
-- Also auto-bootstrapped by CloudflareD1ClientProvider.bootstrapSchema()

CREATE TABLE IF NOT EXISTS products (
    id TEXT PRIMARY KEY,
    sku TEXT NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    unit TEXT NOT NULL DEFAULT 'Crate',
    stock_qty INTEGER NOT NULL DEFAULT 0,
    tray_stock INTEGER NOT NULL DEFAULT 0,
    piece_stock INTEGER NOT NULL DEFAULT 0,
    pieces_per_tray INTEGER NOT NULL DEFAULT 20,
    mrp REAL NOT NULL DEFAULT 0.0,
    selling_price REAL NOT NULL DEFAULT 0.0,
    purchase_cost REAL,
    location_id TEXT NOT NULL DEFAULT 'wh_main',
    is_active INTEGER NOT NULL DEFAULT 1,
    updated_at INTEGER NOT NULL DEFAULT 0,
    updated_at_iso TEXT
);

CREATE TABLE IF NOT EXISTS product_variants (
    id TEXT PRIMARY KEY,
    product_id TEXT NOT NULL,
    attribute_type TEXT NOT NULL,
    attribute_value TEXT NOT NULL,
    variant_name TEXT NOT NULL,
    sku TEXT NOT NULL,
    stock_qty INTEGER NOT NULL DEFAULT 0,
    price_adjustment REAL NOT NULL DEFAULT 0.0,
    mrp_adjustment REAL NOT NULL DEFAULT 0.0,
    is_active INTEGER NOT NULL DEFAULT 1,
    updated_at INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS categories (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    starting_price REAL,
    price_range TEXT,
    description TEXT,
    is_available INTEGER NOT NULL DEFAULT 1,
    updated_at INTEGER NOT NULL DEFAULT 0,
    updated_at_iso TEXT
);

CREATE TABLE IF NOT EXISTS orders (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL,
    shop_name TEXT NOT NULL,
    customer_name TEXT NOT NULL DEFAULT '',
    staff_id TEXT NOT NULL,
    staff_name TEXT NOT NULL,
    product_quantity INTEGER NOT NULL DEFAULT 0,
    quantity_type TEXT NOT NULL DEFAULT 'TRAY',
    tray_quantity INTEGER NOT NULL DEFAULT 0,
    piece_quantity INTEGER NOT NULL DEFAULT 0,
    total_amount REAL NOT NULL DEFAULT 0.0,
    total_retailer_margin REAL NOT NULL DEFAULT 0.0,
    payment_mode TEXT NOT NULL DEFAULT 'CASH',
    cash_received REAL NOT NULL DEFAULT 0.0,
    delivery_status TEXT NOT NULL DEFAULT 'DELIVERED',
    order_status TEXT NOT NULL DEFAULT 'CONFIRMED',
    idempotency_key TEXT,
    timestamp INTEGER NOT NULL DEFAULT 0,
    created_at_iso TEXT
);

CREATE TABLE IF NOT EXISTS order_items (
    id TEXT PRIMARY KEY,
    order_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    product_name TEXT NOT NULL,
    sku TEXT NOT NULL,
    unit TEXT NOT NULL,
    mrp REAL NOT NULL DEFAULT 0.0,
    selling_price REAL NOT NULL DEFAULT 0.0,
    quantity INTEGER NOT NULL DEFAULT 0,
    line_total REAL NOT NULL DEFAULT 0.0,
    line_retailer_margin REAL NOT NULL DEFAULT 0.0,
    variant_id TEXT,
    variant_name TEXT
);

CREATE TABLE IF NOT EXISTS stock_movements (
    id TEXT PRIMARY KEY,
    product_id TEXT NOT NULL,
    movement_type TEXT NOT NULL,
    tray_quantity INTEGER NOT NULL DEFAULT 0,
    piece_quantity INTEGER NOT NULL DEFAULT 0,
    unit TEXT NOT NULL DEFAULT 'Crate',
    source_location TEXT NOT NULL DEFAULT 'wh_main',
    destination_location TEXT NOT NULL DEFAULT 'wh_main',
    reference_id TEXT,
    notes TEXT,
    performed_by TEXT NOT NULL DEFAULT 'ADMIN',
    created_at_iso TEXT
);

CREATE TABLE IF NOT EXISTS shops (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    owner_name TEXT NOT NULL,
    phone TEXT NOT NULL,
    address TEXT NOT NULL,
    route TEXT NOT NULL,
    credit_limit REAL NOT NULL DEFAULT 0.0,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    registered_by_staff_id TEXT NOT NULL DEFAULT '',
    registered_by_staff_name TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_orders_timestamp ON orders(timestamp DESC);
CREATE INDEX IF NOT EXISTS idx_variants_product ON product_variants(product_id);
CREATE INDEX IF NOT EXISTS idx_order_items_order ON order_items(order_id);
