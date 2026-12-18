package me.batuhan.queryslope.examples.dashboard;

record OrderSummary(Long id, String reference, String customer) {

  static OrderSummary of(Order order) {
    return new OrderSummary(order.getId(), order.getReference(), order.getCustomer().getName());
  }
}
