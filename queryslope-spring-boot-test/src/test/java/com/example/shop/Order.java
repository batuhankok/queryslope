package com.example.shop;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "orders")
class Order {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE)
  private Long id;

  private String reference;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Customer customer;

  protected Order() {}

  Order(String reference, Customer customer) {
    this.reference = reference;
    this.customer = customer;
  }

  String getReference() {
    return reference;
  }

  Customer getCustomer() {
    return customer;
  }
}
