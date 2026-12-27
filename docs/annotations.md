# Annotations and scopes

## Limits

| Annotation | Fails the test if |
| --- | --- |
| `@MaxQueries(n)` | more than n JDBC executions ran |
| `@MaxSelects(n)`, `@MaxInserts(n)`, `@MaxUpdates(n)` | more than n executions of this kind ran |
| `@NoDeletes` | a `DELETE` ran |
| `@NoWrites` | a statement modified rows or the schema, or called a procedure |
| `@NoNPlusOne` | a `SELECT` ran at least five times with different parameters |
| `@RecordCallSites` | never. It adds the code location of each statement to messages and reports |

```java
@Test
@MaxQueries(2)
@NoWrites
void shouldShowAnOrder() {
  orderService.find(orderId);
}
```

Annotations can be combined. On a class they apply to all test methods, and an annotation on a method replaces
the same annotation on the class. They can also be used as meta-annotations:

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Test
@MaxQueries(1)
@NoWrites
@interface SingleReadTest {}
```

If the test itself fails, its exception is reported and the limits are not checked.

## Scopes

Annotations measure the whole body of the test method. Declare a `QuerySlopeScope` parameter to measure a part
of it:

```java
@Test
void shouldRenameACustomer(QuerySlopeScope scope) {
  Measurement measurement = scope.measure(() -> customerService.rename(id, "New name"));

  QuerySlopeAssertions.assertThat(measurement).hasAtMostUpdates(1).hasNoDeletes();
}
```

`scope.capture` also returns the value of the measured code. In a `@QueryScalingTest`, limits apply to the
scope of each size.

## What is measured

- `@BeforeEach`, `@AfterEach` and the surrounding transaction are excluded. A scope measures only its callback.
- If a JPA persistence context is bound to the test transaction, it is flushed and cleared before a
  measurement, and the second-level cache is evicted. Entities of the fixture are detached afterwards.
- The persistence context is flushed again before the measurement ends, so that pending changes count.
- An execution is one call to a JDBC `execute` method. A batch of 50 inserts is one execution with 50
  statements.
- Rows and column values count when the measured code reads them. Rows that are read after the measurement ended
  are not included.
- Failed executions are counted. The result contains the exception type and SQLSTATE, but not the message.
- Nested measurements are independent. The outer one includes the executions of the inner one.
- Only the thread that opened the measurement is measured. See [Limitations](limitations.md#threads).

## What is stored

Statements are stored without literals, numbers and comments. SQL that cannot be redacted reliably is counted
without its text. Bind values are never stored. Salted hashes tell identical and different parameters apart
while a measurement runs, and only the number of distinct combinations is reported.

A measurement keeps the details of up to 10,000 executions and 1,000 different statements.
`Measurement.isTruncated()` reports dropped details. Counts stay exact.

## Without annotations

`queryslope-jdbc` measures code without a test framework:

```java
DataSource observed = QuerySlopeDataSource.wrap(dataSource);
OrderRepository repository = new OrderRepository(observed);

Measurement measurement = QuerySlope.measure(() -> repository.findAllWithJoin());

assertThat(measurement.isComplete()).isTrue();
assertThat(measurement.executionCount(StatementCategory.SELECT)).isEqualTo(1);
```

`QuerySlope.capture` returns the result of the measured code as well, and `QuerySlope.attempt` keeps the
measurement if the code throws an exception.
