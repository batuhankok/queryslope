package com.example.shop;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the application with its own database on a free port. */
public final class TestApplication {

  private TestApplication() {}

  public static ConfigurableApplicationContext run(String... arguments) {
    List<String> all = new ArrayList<>(List.of(arguments));
    all.add("--spring.datasource.generate-unique-name=true");
    return SpringApplication.run(ShopApplication.class, all.toArray(String[]::new));
  }

  public static URI url(ConfigurableApplicationContext application, String path) {
    String port = application.getEnvironment().getRequiredProperty("local.server.port");
    return URI.create("http://localhost:" + port + path);
  }
}
