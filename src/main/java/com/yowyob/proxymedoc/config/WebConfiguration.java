package com.yowyob.proxymedoc.config;

import java.nio.file.Paths;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.config.ResourceHandlerRegistry;
import org.springframework.web.reactive.config.WebFluxConfigurer;

/**
 * Fichiers envoyés servis sous /uploads/** (photos, notices). Les ordonnances et les documents
 * légaux sont filtrés par la configuration de sécurité.
 */
@Configuration
public class WebConfiguration implements WebFluxConfigurer {

    @Value("${app.upload-dir:uploads}")
    private String dossier;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(Paths.get(dossier).toAbsolutePath().normalize().toUri().toString());
    }
}
