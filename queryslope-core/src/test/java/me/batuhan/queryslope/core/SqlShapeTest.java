package me.batuhan.queryslope.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import me.batuhan.queryslope.core.SqlShape.Omission;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class SqlShapeTest {

  private static final int MAX_LENGTH = 2_000;
  private static final String SECRET = "s3cr3tvalue";

  private static SqlShape standard(String sql) {
    return SqlShape.of(sql, SqlSyntax.STANDARD, MAX_LENGTH);
  }

  private static SqlShape unknown(String sql) {
    return SqlShape.of(sql, SqlSyntax.UNKNOWN, MAX_LENGTH);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '\u0001',
      textBlock =
          """
          SELECT * FROM users WHERE id = 42                  | select * from users where id = ?
          select  *\tfrom users where id=?                   | select * from users where id = ?
          SELECT id FROM users WHERE name = 'O''Hara'        | select id from users where name = ?
          SELECT id FROM items WHERE price > 1.5e-3          | select id from items where price > ?
          SELECT id FROM items WHERE a = -5 OR flags = 0xFF  | select id from items where a = - ? or flags = ?
          SELECT id FROM users WHERE active = TRUE           | select id from users where active = ?
          SELECT id FROM users WHERE email IS NULL           | select id from users where email is null
          SELECT u1.line2 FROM u1 -- trailing note           | select u1.line2 from u1
          SELECT /* hint 7 */ id FROM users                  | select id from users
          SELECT "Name" FROM "Order" WHERE "Id" = 1          | select "Name" from "Order" where "Id" = ?
          SELECT `Name` FROM `Order`                         | select `Name` from `Order`
          SELECT id FROM users WHERE id IN (1, 2, 3)         | select id from users where id in (?, ...)
          SELECT id FROM users WHERE id in (?)               | select id from users where id in (?, ...)
          SELECT id FROM items WHERE stock IN (-1, +2)       | select id from items where stock in (?, ...)
          SELECT id FROM users WHERE id IN (SELECT 1 FROM x) | select id from users where id in (select ? from x)
          SELECT count(*) FROM users                         | select count(*) from users
          SELECT data->>'k' FROM docs WHERE d #>> '{a}' = $1 | select data ->> ? from docs where d #>> ? = ?
          SELECT ?::jsonb, E'it\\'s', N'x', U&'y'            | select ?::jsonb, ?, ?, ?
          SELECT $$it's$$, $tag$a $$ b$tag$                  | select ?, ?
          INSERT INTO users (id, name) VALUES (1, 'Ada');    | insert into users(id, name) values (?, ?)
          SELECT id FROM users WHERE name = :name            | select id from users where name = :name
          """)
  void shouldNormalizeStatements(String sql, String expected) {
    assertThat(standard(sql).text()).contains(expected);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '\u0001',
      textBlock =
          """
          select 1                                                               | SELECT
          (select 1) union (select 2)                                            | SELECT
          values (1)                                                             | SELECT
          /* note */ insert into users values (1)                                | INSERT
          replace into users values (1)                                          | INSERT
          update users set active = 1                                            | UPDATE
          delete from users                                                      | DELETE
          merge into users using staged on (id = key) when matched then delete   | MERGE
          {call refresh_totals(1)}                                               | CALL
          {? = call compute_total(?)}                                            | CALL
          create table users (id int)                                            | DDL
          truncate table users                                                   | DDL
          set search_path to shop                                                | OTHER
          explain select 1                                                       | OTHER
          with recent as (select 1) select * from recent                         | SELECT
          with recent as (select 1) insert into archive select * from recent     | INSERT
          with gone as (delete from users returning *) select * from gone        | DELETE
          select id from final table (insert into users values (1))              | INSERT
          select (replace(name, 'x', 'y')) from users                            | SELECT
          select * from users for update                                         | SELECT
          select 1;                                                              | SELECT
          select 1; delete from users                                            | UNKNOWN
          frobnicate the table                                                   | UNKNOWN
          """)
  void shouldCategorizeStatements(String sql, StatementCategory expected) {
    assertThat(standard(sql).category()).isEqualTo(expected);
  }

  @Test
  void shouldTreatEmptyAndMissingSqlAsUnknown() {
    assertThat(standard("  -- nothing").category()).isEqualTo(StatementCategory.UNKNOWN);
    assertThat(standard("").category()).isEqualTo(StatementCategory.UNKNOWN);
    assertThat(standard(null).category()).isEqualTo(StatementCategory.UNKNOWN);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT * FROM users WHERE token = 's3cr3tvalue'",
        "SELECT * FROM users WHERE token = '''s3cr3tvalue'''",
        "SELECT * FROM users WHERE token = 'x\\'s3cr3tvalue'",
        "SELECT * FROM users WHERE token = 'x\\' OR name = 's3cr3tvalue'",
        "SELECT * FROM users WHERE token = 'unclosed s3cr3tvalue",
        "SELECT * FROM users WHERE token = N's3cr3tvalue'",
        "SELECT * FROM users WHERE token = q'[it's s3cr3tvalue]'",
        "SELECT * FROM users -- s3cr3tvalue",
        "SELECT * FROM users -- note\rs3cr3tvalue",
        "SELECT * /* s3cr3tvalue */ FROM users",
        "SELECT * /* a /* b */ s3cr3tvalue */ FROM users",
        "SELECT * /*! s3cr3tvalue */ FROM users",
        "SELECT * /* unclosed s3cr3tvalue",
        "SELECT * FROM users WHERE token = $$s3cr3tvalue$$",
        "SELECT * FROM users WHERE token = $x$ $$ s3cr3tvalue $x$",
        "SELECT * FROM users WHERE token = $x$ s3cr3tvalue",
        "SELECT * FROM [user's] WHERE token = 's3cr3tvalue' AND id = [owner's]",
        "SELECT * FROM users WHERE token = \u2018s3cr3tvalue\u2019",
        "CREATE USER app IDENTIFIED BY s3cr3tvalue",
        "ALTER USER app PASSWORD 's3cr3tvalue'",
        "EXEC login s3cr3tvalue",
        "SET password = s3cr3tvalue",
        "SELECT 1; SET password = s3cr3tvalue",
        "frobnicate s3cr3tvalue",
        "{call login('s3cr3tvalue')}",
      })
  void shouldNotExposeValues(String sql) {
    for (SqlSyntax syntax : SqlSyntax.values()) {
      SqlShape shape = SqlShape.of(sql, syntax, MAX_LENGTH);
      assertThat(shape.text().orElse("")).as("%s", syntax).doesNotContain(SECRET);
      assertThat(shape.toString()).as("%s", syntax).doesNotContain(SECRET);
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT * FROM users WHERE token = \"s3cr3tvalue\"",
        "SELECT * FROM users # s3cr3tvalue",
      })
  void shouldOmitTextThatSomeDatabasesReadAsValues(String sql) {
    SqlShape shape = unknown(sql);

    assertThat(shape.omission()).contains(Omission.AMBIGUOUS);
    assertThat(shape.category()).isEqualTo(StatementCategory.UNKNOWN);
    assertThat(shape.isIdentifiable()).isFalse();
    assertThat(shape.toString()).doesNotContain(SECRET);
  }

  @Test
  void shouldShareAShapeBetweenStatementsWithDifferentValues() {
    SqlShape shape = standard("select id from users where name = 'Grace'");

    assertThat(shape)
        .isEqualTo(standard("SELECT id FROM users WHERE name='Ada' -- note"))
        .hasSameHashCodeAs(standard("SELECT id FROM users WHERE name='Ada' -- note"));
    assertThat(standard("select id from users")).isNotEqualTo(standard("select name from users"));
    assertThat(standard("select \"id\" from users"))
        .isNotEqualTo(standard("select \"name\" from users"));
  }

  @Test
  void shouldKeepTheFingerprintOfOverlongStatements() {
    String first = "select a from " + "x".repeat(50);
    String second = "select a from " + "y".repeat(50);

    SqlShape shape = SqlShape.of(first, SqlSyntax.STANDARD, 20);

    assertThat(shape.text()).isEmpty();
    assertThat(shape.omission()).contains(Omission.TOO_LONG);
    assertThat(shape.category()).isEqualTo(StatementCategory.SELECT);
    assertThat(shape.isIdentifiable()).isTrue();
    assertThat(shape).isNotEqualTo(SqlShape.of(second, SqlSyntax.STANDARD, 20));
    assertThat(shape.fingerprint()).isEqualTo(standard(first).fingerprint());
  }

  @ParameterizedTest
  @EnumSource(SqlSyntax.class)
  void shouldAcceptEveryPrefixOfAComplexStatement(SqlSyntax syntax) {
    String sql =
        "WITH x AS (SELECT \"a\", 'b''c', $t$d$t$, 1e-5 /* e */ FROM f -- g\n WHERE h IN (1, ?)) "
            + "SELECT * FROM x WHERE i::text = E'\\'' AND j #>> '{k}' = :l;";
    for (int end = 0; end <= sql.length(); end++) {
      assertThat(SqlShape.of(sql.substring(0, end), syntax, MAX_LENGTH)).isNotNull();
    }
  }

  @Test
  void shouldRejectANonPositiveLength() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> SqlShape.of("select 1", SqlSyntax.STANDARD, 0));
  }
}
