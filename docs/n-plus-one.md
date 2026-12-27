# N+1 queries

An N+1 problem is one query for a list and another query for each of its elements. It is easy to miss, because
the code is correct and a test with a few records runs fast.

```java
List<OrderSummary> listLazily() {
  return orders.findAllOrdered().stream()
      .map(order -> new OrderSummary(order.getReference(), order.getCustomer().getName()))
      .toList();
}
```

`getCustomer()` returns a proxy. Reading the name loads the customer with its own query.

## Find it

A [scaling test](scaling-tests.md) shows that the number of queries follows the number of orders. This is the
output of the [JPA example](../examples/jpa-postgresql) on PostgreSQL 17, with one customer per order:

```text
Query scaling check failed for LazyOrderListDemo.shouldListOrdersWithOneQuery

1 query repeats for each record (N+1).

    size   queries   selects  statements      rows    values      ms
       1         2         2           2         2         6      34
      10        11        11          11        20        60       8
     100       101       101         101       200       600      36
    1000      1001      1001        1001      2000      6000     142

Growth: LINEAR. Each additional record costs about 1.00 queries.
Each additional record reads 2.00 rows with 6.00 values.

N+1 query: select c1_0.id, c1_0.name from customers c1_0 where c1_0.id = ?
  executions by size: 1=1, 10=10, 100=100, 1000=1000
  Each additional record costs about 1.00 queries.
      at me.batuhan.queryslope.examples.jpa.OrderService.summarize(OrderService.java:41)
```

The last line requires `@RecordCallSites`. Run the example yourself:

```bash
./mvnw -pl examples/jpa-postgresql -am verify -DskipTests -Pshow-n-plus-one
```

`@NoNPlusOne` is a cheaper check without several sizes. It looks for a `SELECT` that ran at least five times
with different parameters, so the fixture needs at least five distinct related records. It cannot tell an N+1
problem from code that executes a fixed number of similar queries.

In a running application, the [dashboard](dashboard.md) marks requests with the same pattern.

## Fix it

Measured with the same example:

| Method | 1 | 10 | 100 | 1000 | Growth |
| --- | --- | --- | --- | --- | --- |
| Lazy relation, read for each order | 2 | 11 | 101 | 1001 | `LINEAR` |
| `join fetch` | 1 | 1 | 1 | 1 | `CONSTANT` |

Load a relation that is always needed together with its owner:

```java
@Query("select o from Order o join fetch o.customer order by o.reference")
List<Order> findAllWithCustomer();
```

An `@EntityGraph` has the same effect. A projection that selects only the required columns avoids entities
altogether.

A `join fetch` of a collection multiplies the rows of the result and does not work well with pagination. Batch
fetching loads the collections of several owners at once instead:

```java
@ElementCollection
@BatchSize(size = 25)
private Set<String> titles = new HashSet<>();
```

| Orders | 25 | 100 | 400 | 1000 |
| --- | --- | --- | --- | --- |
| Queries | 2 | 5 | 17 | 41 |

QuerySlope classifies this as `BATCHED` and accepts it by default. Use `maxQueryGrowthRatio` if the count must
not grow that much. A `join fetch` of the collection executes only one query, so set
[`maxValuesPerRecord`](scaling-tests.md#rows-and-values) to detect it.

## Keep it fixed

Keep the scaling test, or record a [baseline](baselines.md) that also covers queries without a limit.
