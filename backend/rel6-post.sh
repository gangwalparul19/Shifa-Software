echo "== flyway (latest two) =="
sudo mysql -N shifa_dashboard -e "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 2"
echo "== new column present =="
sudo mysql -N shifa_dashboard -e "SELECT COLUMN_NAME, COLUMN_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='shifa_dashboard' AND TABLE_NAME='orders' AND COLUMN_NAME='quikshipx_failed_at'"
echo "== new index present =="
sudo mysql -N shifa_dashboard -e "SELECT INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA='shifa_dashboard' AND TABLE_NAME='orders' AND INDEX_NAME='ix_orders_qsx_failed_at' LIMIT 1"
echo "== open shipping failures on prod (count, earliest, latest, rows with no time) =="
sudo mysql -N shifa_dashboard -e "SELECT COUNT(*), MIN(quikshipx_failed_at), MAX(quikshipx_failed_at), COALESCE(SUM(quikshipx_failed_at IS NULL),0) FROM orders WHERE active=1 AND delivery_method='QUIKSHIPX' AND quikshipx_failure_reason IS NOT NULL AND order_status IN ('APPROVED','LABEL_GENERATED','PACKED','HANDED_TO_DELIVERY')"
echo "== of those, handed over with no tracking id yet =="
sudo mysql -N shifa_dashboard -e "SELECT COUNT(*) FROM orders o LEFT JOIN order_shipments s ON s.order_id=o.id WHERE o.active=1 AND o.delivery_method='QUIKSHIPX' AND o.quikshipx_failure_reason IS NOT NULL AND o.order_status IN ('APPROVED','LABEL_GENERATED','PACKED','HANDED_TO_DELIVERY') AND (s.awb IS NULL OR s.awb='')"
echo "== journal since restart: error-ish lines =="
sudo journalctl -u shifa-oms --since "-30 min" --no-pager | grep -ciE "ERROR|OutOfMemory|APPLICATION FAILED" || true
echo "== new endpoints reject anonymous callers (expect 401) =="
curl -s -o /dev/null -w "shipping_failures=%{http_code} " https://shifa.weblithic.online/api/admin/shipping-failures
curl -s -o /dev/null -w "in_house=%{http_code} " https://shifa.weblithic.online/api/admin/dashboard/in-house
curl -s -o /dev/null -w "move=%{http_code}\n" -X POST -H 'Content-Type: application/json' -d '{"ids":[1]}' https://shifa.weblithic.online/api/admin/shipping-failures/move-to-in-house
echo "== disk =="
df -h / | tail -1
echo POST_COMPLETE
