package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Signal temps réel (NOT-03) : « une notification vient d'arriver ». Il ne porte pas le message :
 * le client relit sa boîte de réception, qui fait foi (un signal peut se perdre).
 */
public record SignalNotification(TypeNotification type, LocalDateTime date) {
}
