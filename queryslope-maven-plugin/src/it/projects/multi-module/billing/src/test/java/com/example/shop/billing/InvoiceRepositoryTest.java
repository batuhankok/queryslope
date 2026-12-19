package com.example.shop.billing;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import me.batuhan.queryslope.jdbc.QuerySlopeDataSource;
import me.batuhan.queryslope.junit5.MaxQueries;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

class InvoiceRepositoryTest {

  @Test
  @MaxQueries(3)
  void shouldLoadInvoices() throws SQLException {
    JdbcDataSource h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:billing");
    try (Connection connection = QuerySlopeDataSource.wrap(h2).getConnection();
        Statement statement = connection.createStatement()) {
      for (int i = 0; i < Integer.getInteger("queries", 1); i++) {
        statement.executeQuery("select 1").close();
      }
    }
  }
}
