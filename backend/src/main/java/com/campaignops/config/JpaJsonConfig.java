package com.campaignops.config;

import org.hibernate.cfg.AvailableSettings;
import org.hibernate.type.format.jackson.JacksonJsonFormatMapper;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Makes Hibernate serialise JSON columns with the application's ObjectMapper. Hibernate's default
 * mapper registers every Jackson module found on the classpath, so e.g. the Scala module pulled in
 * by Kafka would turn JSON arrays into Scala lists.
 */
@Configuration
public class JpaJsonConfig {

    @Bean
    HibernatePropertiesCustomizer jsonFormatMapperCustomizer(ObjectMapper objectMapper) {
        return properties -> properties.put(AvailableSettings.JSON_FORMAT_MAPPER,
                new JacksonJsonFormatMapper(objectMapper));
    }
}
