Manage Mika's built-in Smart Finance, Multi-Currency Wallet Cards, Asset Portfolio & PnL, Budgets, Recurring Salaries/Bills, Wishlist, and Worthful/JSON/CSV Backup Importer.

Always use finance_manage directly (NOT shell or UI automation) when the user asks to inspect, add, edit, delete, or import wallets, transactions, crypto/stock/gold holdings, budgets, or Worthful/CSV backups.
Operations:
- Cards/Wallets: list_cards, upsert_card (supports High-Tier skins), delete_card
- Transactions: log_tx, list_transactions, edit_tx, delete_tx, transfer
- Portfolio & Live Prices: portfolio, add_asset_lot, add_manual_asset, update_asset, delete_asset, refresh_prices
- Budgets/Bills/Settings/Wishlist: summary, add_recurring, set_settings, wishlist
- Backup Import: import_backup with file_path (supports /workspace/... or readable file path) or raw_content for Worthful v2 JSON, Mika JSON, or dated CSV.
