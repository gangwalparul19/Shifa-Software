echo "== SHIPMENT_FAILED events (the new alert) by status =="
sudo mysql -N shifa_dashboard -e "SELECT event_type, status, COUNT(*), MIN(created_at), MAX(created_at) FROM outbox WHERE event_type='SHIPMENT_FAILED' GROUP BY event_type, status"
echo "== bell entries titled QuikShip shipment failed =="
sudo mysql -N shifa_dashboard -e "SELECT COUNT(*), COALESCE(SUM(read_flag=0),0), MIN(created_at), MAX(created_at) FROM admin_notifications WHERE title LIKE 'QuikShip shipment failed%'"
echo "== QuikShip outbox events by type and status =="
sudo mysql -N shifa_dashboard -e "SELECT event_type, status, COUNT(*) FROM outbox WHERE event_type LIKE 'QUIKSHIPX%' OR event_type LIKE 'COURIER_ASSIGN%' GROUP BY event_type, status ORDER BY event_type, status"
echo "== open failures: with a reason but flagged BEFORE this deploy vs after (failed_at) =="
sudo mysql -N shifa_dashboard -e "SELECT SUM(quikshipx_failed_at >= '2026-11-30 02:30:00'), SUM(quikshipx_failed_at < '2026-11-30 02:30:00') FROM orders WHERE active=1 AND delivery_method='QUIKSHIPX' AND quikshipx_failure_reason IS NOT NULL AND order_status IN ('APPROVED','LABEL_GENERATED','PACKED','HANDED_TO_DELIVERY')"
echo "== real ERROR-level journal lines since the restart (count, then first 5) =="
sudo journalctl -u shifa-oms --since "2026-11-30 02:30:00" --no-pager | grep -cE " ERROR [0-9]+ " || true
sudo journalctl -u shifa-oms --since "2026-11-30 02:30:00" --no-pager | grep -E " ERROR [0-9]+ " | head -5 | cut -c1-300
echo CHECK_COMPLETE
