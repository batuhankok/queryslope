# Query report

6 tests measured. 2 tests violated query limits. 2 tests failed for other reasons. 1 test was aborted.

Baseline comparison: 1 regression.

5 tests are not part of the baseline.

## Changes

| Test | Result | Details |
| --- | --- | --- |
| <code>com.example.shop.OrderServiceTest&#35;shouldLoadOrders(int)</code> | REGRESSED | <code>Size 1&#58; the number of queries increased from 1 to 2.</code><br><code>Size 10&#58; the number of queries increased from 1 to 11.</code><br><code>Size 100&#58; the number of queries increased from 1 to 101.</code><br><code>The number of N&#43;1 queries increased from 0 to 1.</code> |

## Tests

| Test | Result | Growth | Queries |
| --- | --- | --- | --- |
| <code>billing&#58; InvoiceTest&#35;shouldBeSkipped</code> | Aborted |  |  |
| <code>billing&#58; InvoiceTest&#35;shouldCallARemoteService</code> | Limit violated |  | at least 1 |
| <code>billing&#58; InvoiceTest&#35;shouldFail</code> | Test failed |  |  |
| <code>billing&#58; InvoiceTest&#35;shouldStayWithinLimits</code> | Passed |  | 2 |
| <code>OrderServiceTest&#35;shouldLoadCustomers</code> | Test failed | INCONCLUSIVE | 0: 0, 1: 1, 10: not measured |
| <code>OrderServiceTest&#35;shouldLoadOrders</code> | Limit violated | LINEAR | 1: 2, 10: 11, 100: 101 |

## Violated limits

<code>billing&#58;com.example.billing.InvoiceTest&#35;shouldCallARemoteService()</code>

<pre>
The measurement is incomplete. Executions on other threads without a measurement&#58; 1.
</pre>

<code>com.example.shop.OrderServiceTest&#35;shouldLoadOrders(int)</code>

<pre>
1 query repeats for each record (N&#43;1).
</pre>
