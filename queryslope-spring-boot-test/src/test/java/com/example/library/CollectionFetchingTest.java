package com.example.library;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import java.util.ArrayList;
import java.util.List;
import me.batuhan.queryslope.junit5.QueryScalingTest;
import me.batuhan.queryslope.junit5.QuerySlopeScope;
import me.batuhan.queryslope.spring.test.EnableQuerySlope;
import org.hibernate.annotations.BatchSize;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Loads authors with their books, once in batches and once with a join. */
class CollectionFetchingTest {

  private static final int BOOKS = 20;

  @SpringBootApplication
  static class LibraryApplication {}

  @Entity(name = "Author")
  static class Author {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    private String name;
    private String biography;
    private String email;
    private String street;
    private String city;
    private String postalCode;
    private String country;

    @OneToMany(mappedBy = "author", cascade = CascadeType.PERSIST)
    @BatchSize(size = 25)
    private List<Book> books = new ArrayList<>();
  }

  @Entity(name = "Book")
  static class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    private String title;

    @ManyToOne private Author author;
  }

  @SpringBootTest(
      classes = LibraryApplication.class,
      properties = "spring.datasource.url=jdbc:h2:mem:library")
  @EnableQuerySlope
  @Transactional
  abstract static class LibraryCase {

    @Autowired private EntityManager entities;

    void loadAuthors(String query, int size, QuerySlopeScope scope) {
      for (int i = 0; i < size; i++) {
        Author author = new Author();
        author.name = "Author " + i;
        for (int number = 1; number <= BOOKS; number++) {
          Book book = new Book();
          book.title = "Volume " + number;
          book.author = author;
          author.books.add(book);
        }
        entities.persist(author);
      }

      List<Integer> books =
          scope
              .capture(() ->
                  entities.createQuery(query, Author.class).getResultList().stream()
                      .map(author -> author.books.size())
                      .toList())
              .value();

      assertThat(books).hasSize(size).containsOnly(BOOKS);
    }
  }

  static class BatchCase extends LibraryCase {

    @QueryScalingTest(
        sizes = {25, 100, 200},
        maxRowsPerRecord = 21,
        maxValuesPerRecord = 68)
    void loadAuthors(int size, QuerySlopeScope scope) {
      loadAuthors("select a from Author a", size, scope);
    }
  }

  static class JoinCase extends LibraryCase {

    @QueryScalingTest(
        sizes = {25, 100, 200},
        maxRowsPerRecord = 21,
        maxValuesPerRecord = 68)
    void loadAuthors(int size, QuerySlopeScope scope) {
      loadAuthors("select a from Author a join fetch a.books", size, scope);
    }
  }

  private static List<String> failuresOf(Class<?> testClass) {
    EngineExecutionResults results =
        EngineTestKit.engine("junit-jupiter")
            .configurationParameter("queryslope.report.enabled", "false")
            .selectors(DiscoverySelectors.selectClass(testClass))
            .execute();
    results.testEvents().assertStatistics(stats -> stats.started(3).succeeded(3));
    return results.allEvents().failed().stream()
        .map(event -> event.getRequiredPayload(TestExecutionResult.class))
        .map(result -> result.getThrowable().orElseThrow().getMessage())
        .toList();
  }

  @Test
  void shouldAcceptBatchFetchingOfACollection() {
    assertThat(failuresOf(BatchCase.class)).isEmpty();
  }

  /** The join reads fewer rows than the batches, but repeats the author for each book. */
  @Test
  void shouldRejectAJoinThatRepeatsTheParentForEachElement() {
    assertThat(failuresOf(JoinCase.class))
        .singleElement()
        .asString()
        .contains("Expected at most 68.00 values for each additional record but read 220.00.")
        .contains("Growth: CONSTANT.")
        .contains("Each additional record reads 20.00 rows with 220.00 values.")
        .doesNotContain("Expected at most 21.00 rows");
  }
}
