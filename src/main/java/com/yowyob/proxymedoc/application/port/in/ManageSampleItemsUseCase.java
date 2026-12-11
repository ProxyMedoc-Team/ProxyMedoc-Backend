package com.yowyob.proxymedoc.application.port.in;

import java.util.UUID;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.proxymedoc.domain.model.SampleItem;

public interface ManageSampleItemsUseCase {
    Mono<SampleItem> create(CreateSampleItemCommand command);
    Flux<SampleItem> listByTenant(UUID tenantId);
}

