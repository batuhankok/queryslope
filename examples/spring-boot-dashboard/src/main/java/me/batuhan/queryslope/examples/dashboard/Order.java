package me.batuhan.queryslope.examples.dashboard;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "orders")
class Order {

  @Id private Long id;

  private String reference;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Customer customer;

  Long getId() {
    return id;
  }

  String getReference() {
    return reference;
  }

  Customer getCustomer() {
    return customer;
  }
}
