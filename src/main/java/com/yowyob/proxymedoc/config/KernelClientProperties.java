package com.yowyob.proxymedoc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "yowyob.kernel")
public record KernelClientProperties(String baseUrl, String clientId, String apiKey, String tenantId) {

    /**
     * Le tenant est facultatif : DevStarter ne fournit que le Client ID et la clé API, le Kernel
     * pouvant retrouver le tenant à partir de l'application. Vide = on ne l'envoie pas.
     */
    public boolean aTenant() {
        return tenantId != null && !tenantId.isBlank();
    }
}

