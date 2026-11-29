# Monthly promotions

This feature design explains monthly promotional news selection and delivery, the receipt lifecycle, and the boundary with future discount redemption. See [accounts and access](./accounts-and-access.md) for authentication and role contracts, and the [data model](../data-model.md#logical-model) for entity relationships.

## Monthly selection and customer delivery

The application stores reusable promotion content and makes one random selection per local calendar month. That selection is shared by all customers using the same application database. A separate `(month_start, customer_id)` display receipt prevents repeats for each customer; selections and receipts persist across restarts.

Only a signed-in Customer-role session receives automatic notifications. Staff accounts do not receive them even though they also have customer profiles. Opening the notification counts as display; dismissal or acknowledgement is not required.

The application checks on startup, customer login, focus regain, and a detected month boundary. Startup can select the month's promotion before login, but presentation waits until customer login and profile loading have settled. An opening after the first day still receives the current month's promotion. Calendar eligibility uses the desktop timezone; selection and display timestamps are stored in UTC. If no eligible content exists, login continues and a later trigger may retry.

## Presentation and receipt lifecycle

1. [`PromotionService`](../../../src/business/application/promotion/PromotionService.java) loads the existing monthly selection or selects eligible content and stores the choice by month. The persisted month key resolves competing selection attempts to the same shared choice.
2. For a current customer session without a receipt, the service issues a pending presentation handle. The handle must still match the session generation and local month before presentation.
3. [`PromotionNotificationController`](../../../src/presentation/access/PromotionNotificationController.java) opens the [notification dialog](../../../src/presentation/access/PromotionNotificationDialog.java). When the dialog reports actual visibility, the service marks the customer/month as shown in memory and issues an immutable delivery event with the original customer, month, and display timestamp.
4. The process-owned [`PromotionDeliveryQueue`](../../../src/presentation/access/PromotionDeliveryQueue.java) persists that event through the promotion repository scope. Receipt insertion is idempotent. Closing the notification does not create the receipt.
5. If presentation is cancelled before visibility, no delivery event or receipt is created. If the customer logs out after visibility, the issued event remains valid and queued persistence retains its original identity.

After a failed receipt write, in-process shown state suppresses repeats and the queue retains the event for retry on a later focus, login, or month-boundary trigger. Orderly logout/shutdown attempts a bounded flush off the Swing event-dispatch thread; shutdown finishes worker handling before persistence resources are closed. A crash or an unsuccessful final flush before durable receipt commit can permit a repeat after restart. The feature does not guarantee exactly-once visible delivery across process failure.

The entity model separates reusable `Promotion` content, the shared `MonthlyPromotionSelection`, and `CustomerPromotionDisplayReceipt`. Each selection references one promotion; a selection can have many customer receipts, and each customer can have receipts for multiple months. The `(month_start, customer_id)` key permits at most one durable receipt per customer/month.

## Promotional content and future discounts

The [V4 SQL migration](../../../resources/db/migration/V4__monthly_promotions.sql) seeds 12 worldwide destination-oriented promotional messages and adds customer-specific display receipts. It retains V1's database-wide receipt table for compatibility without using that table to suppress customer deliveries. Promotion content has no administrator editor.

Messages include optional coupon code, percentage, and destination metadata. The destination references the existing airport table. The notification feature does not validate codes or change fares. When booking/payment is implemented, its feature owner should add code validation and price application before treating these codes as redeemable. Storing the metadata does not implement checkout redemption.

---

## Related documentation

[Documentation index](../../README.md) · [Accounts and access](./accounts-and-access.md) · [Data model](../data-model.md) · [Migration catalogue](../../../resources/db/migration/README.md) · [UML diagrams](../uml/README.md)
