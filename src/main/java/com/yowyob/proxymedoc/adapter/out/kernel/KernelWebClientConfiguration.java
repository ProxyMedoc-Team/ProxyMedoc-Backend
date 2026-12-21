package com.yowyob.proxymedoc.adapter.out.kernel;

import com.yowyob.proxymedoc.config.KernelClientProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class KernelWebClientConfiguration {

  @Bean
  WebClient kernelWebClient(KernelClientProperties properties) {
    WebClient.Builder builder = WebClient.builder()
        .baseUrl(properties.baseUrl())
        .defaultHeader("X-Client-Id", properties.clientId())
        .defaultHeader("X-Api-Key", properties.apiKey())
        .defaultHeader(HttpHeaders.ACCEPT, "application/json");
    // Tenant facultatif : sans valeur, l'en-tête n'est pas envoyé (le Kernel le déduit de l'application).
    if (properties.aTenant()) {
      builder.defaultHeader("X-Tenant-Id", properties.tenantId());
    }
    return builder.build();
  }
}
