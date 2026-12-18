package me.batuhan.queryslope.examples.dashboard;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface OrderRepository extends JpaRepository<Order, Long> {

  @Query("select o from Order o order by o.id")
  List<Order> findAllOrdered();

  @Query("select o from Order o join fetch o.customer order by o.id")
  List<Order> findAllWithCustomer();
}
