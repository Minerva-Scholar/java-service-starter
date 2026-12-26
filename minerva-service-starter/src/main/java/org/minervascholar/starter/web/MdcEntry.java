package org.minervascholar.starter.web;

import org.slf4j.MDC;

record MdcEntry(String key, String previousValue) implements AutoCloseable {

    static MdcEntry put(String key, String value) {
        MdcEntry entry = new MdcEntry(key, MDC.get(key));
        MDC.put(key, value);
        return entry;
    }

    @Override
    public void close() {
        if (previousValue == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, previousValue);
        }
    }
}
