package me.batuhan.queryslope.examples.jpa;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "orders")
class Order {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE)
  private Long id;

  private String reference;

  private boolean shipped;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Customer customer;

  @ElementCollection
  @CollectionTable(name = "order_titles", joinColumns = @JoinColumn(name = "order_id"))
  @Column(name = "title")
  @BatchSize(size = 25)
  private Set<String> titles = new HashSet<>();

  protected Order() {}

  Order(String reference, Customer customer, Set<String> titles) {
    this.reference = reference;
    this.customer = customer;
    this.titles.addAll(titles);
  }

  void ship() {
    shipped = true;
  }

  Long getId() {
    return id;
  }

  String getReference() {
    return reference;
  }

  boolean isShipped() {
    return shipped;
  }

  Customer getCustomer() {
    return customer;
  }

  Set<String> getTitles() {
    return titles;
  }
}
