package com.reservations.api.resource.service;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;

@Component
public class ResourceNameNormalizer {

    public String normalize(String rawName) {
        Objects.requireNonNull(rawName, "rawName must not be null");
        String normalized = Normalizer.normalize(rawName, Normalizer.Form.NFC).strip();
        normalized = normalized.replaceAll("\\s+", " ");
        return normalized.toLowerCase(Locale.ROOT);
    }
}
