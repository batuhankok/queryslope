package com.example.shop;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OrderController {

  private static final String CUSTOMER = "select name from customers where id = ?";

  private final JdbcTemplate jdbc;

  OrderController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping("/orders")
  List<String> orders(@RequestParam(defaultValue = "6") int limit) {
    List<String> result = new ArrayList<>();
    List<Integer> customers =
        jdbc.queryForList(
            "select customer_id from orders order by id fetch first ? rows only",
            Integer.class,
            limit);
    for (Integer customer : customers) {
      result.add(jdbc.queryForObject(CUSTOMER, String.class, customer));
    }
    return result;
  }

  @GetMapping("/customers/{id}")
  String customer(@PathVariable int id) {
    return jdbc.queryForObject(CUSTOMER, String.class, id);
  }

  @PostMapping("/orders")
  @ResponseStatus(HttpStatus.CREATED)
  void create(@RequestParam int customer) {
    jdbc.update("insert into orders (customer_id) values (?)", customer);
  }

  @GetMapping("/export")
  Callable<String> export() {
    jdbc.queryForObject("select count(*) from orders", Integer.class);
    return () -> {
      jdbc.queryForObject("select count(*) from customers", Integer.class);
      return "done";
    };
  }

  @GetMapping("/status")
  String status() {
    return "UP";
  }

  @GetMapping("/archive")
  String archive() {
    return jdbc.queryForObject("select name from archived_orders", String.class);
  }
}
