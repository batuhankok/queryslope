package me.batuhan.queryslope.spring.test;

import jakarta.persistence.Cache;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.Collection;
import java.util.function.Consumer;
import me.batuhan.queryslope.junit5.MeasurementLifecycle;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.ClassUtils;

/** Keeps cached entities and pending changes from distorting measurements. */
final class JpaMeasurementLifecycle implements MeasurementLifecycle {

  private static final boolean HIBERNATE_PRESENT =
      ClassUtils.isPresent("org.hibernate.Cache", JpaMeasurementLifecycle.class.getClassLoader());

  private final Collection<EntityManagerFactory> factories;

  JpaMeasurementLifecycle(ListableBeanFactory beanFactory) {
    this.factories =
        BeanFactoryUtils.beansOfTypeIncludingAncestors(beanFactory, EntityManagerFactory.class)
            .values();
  }

  @Override
  public void beforeMeasurement() {
    for (EntityManagerFactory factory : factories) {
      flush(factory);
      withBoundEntityManager(factory, holder -> holder.getEntityManager().clear());
      evict(factory.getCache());
    }
  }

  @Override
  public void beforeMeasurementEnds() {
    factories.forEach(JpaMeasurementLifecycle::flush);
  }

  private static void flush(EntityManagerFactory factory) {
    withBoundEntityManager(
        factory,
        holder -> {
          EntityManager entityManager = holder.getEntityManager();
          // After a failed operation the persistence context may be inconsistent.
          if (!holder.isRollbackOnly() && entityManager.isJoinedToTransaction()) {
            entityManager.flush();
          }
        });
  }

  private static void withBoundEntityManager(
      EntityManagerFactory factory, Consumer<EntityManagerHolder> action) {
    if (TransactionSynchronizationManager.getResource(factory)
        instanceof EntityManagerHolder holder) {
      action.accept(holder);
    }
  }

  private static void evict(Cache cache) {
    if (cache == null) {
      return;
    }
    cache.evictAll();
    if (HIBERNATE_PRESENT) {
      HibernateCache.evictQueriesAndCollections(cache);
    }
  }

  /** Loaded only if Hibernate is present. */
  private static final class HibernateCache {

    static void evictQueriesAndCollections(Cache cache) {
      if (cache instanceof org.hibernate.Cache hibernateCache) {
        hibernateCache.evictAllRegions();
      }
    }
  }
}
