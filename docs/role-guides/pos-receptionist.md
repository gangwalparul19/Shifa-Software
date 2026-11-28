# POS Receptionist — Quick-Start Guide

> **Availability:** this role and its screen are built but go live with the next release. Until your administrator
> confirms the update you will not see **POS Counter** on your menu.

As the **POS Receptionist** you work the store counter. A salesperson rings up a walk-in sale, possibly with
only part of the money paid. You collect what is still owed, and the sale completes. You see **only the
counter**: no order list, customers or reports.

## Where you land
After sign-in you go straight to **POS Counter**. Your mobile bottom tabs are **Counter · My Profile**.

## Collect a balance
1. **Open POS Counter.** The queue lists store orders that still owe a balance, newest first. Search by order
   code, customer name or mobile. The list updates by itself when a new sale is rung up.
2. **Open the order.** Check the items and the **balance still due**.
3. **Collect.** Enter the amount (part, or the whole balance), then:
   - the **payment method** (Cash, UPI / QR, Bank transfer, …);
   - for any non-cash method, the **receiving account** (a method such as Credit Card Link chooses its own);
   - the **UTR / reference** if you have it (optional);
   - **proof**: a screenshot or photo. It is required for every collection, **cash included**.
4. **Confirm.** If the customer pays in instalments, the order stays on your list until the total is matched.
   When the balance reaches zero **and** the Payment Verifier has verified the payment taken at the sale, the
   sale completes (Closed) by itself.

## Also on your screen
- **Collected today** — what you collected, per payment method. Use it as your cash drawer and bank tally when
  you close.
- **Paid in full, waiting for the payment check** — nothing more for you to do; the Payment Verifier still has
  to confirm the amount taken at the sale.

## Golden rules
- Never collect more than the balance. The screen shows what remains after your amount.
- Always attach proof.
- Every collection is saved under **your name**.
- If something looks wrong, tell an admin: they can correct a payment or delete a store order with a reason.

## What you cannot do
You cannot ring up sales, open the Orders list, see customers or reports, or approve anything. That is by
design: the role is limited to the counter queue.

## For admins: creating a POS Receptionist
Users → **Add user** → role **POS Receptionist**. Make sure a **Cash** payment method is active in
Settings → Bank, and that each non-cash method you want offered has a receiving account.
