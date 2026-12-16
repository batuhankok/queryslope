package me.batuhan.queryslope.analysis;

/**
 * How a query count develops as the dataset grows.
 *
 * @since 1.0.0
 */
public enum Growth {

  /** The count is the same for every size. */
  CONSTANT,

  /** The count grows in proportion to the size, with fewer than one query per two records. */
  BATCHED,

  /** The count grows in proportion to the size, with at least one query per two records. */
  LINEAR,

  /** Each additional record costs more queries than the previous ones. */
  SUPERLINEAR,

  /** The samples do not support any of the other classifications. */
  INCONCLUSIVE
}
