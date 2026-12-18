package me.batuhan.queryslope.examples.dashboard;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "customers")
class Customer {

  @Id private Long id;

  private String name;

  String getName() {
    return name;
  }
}
