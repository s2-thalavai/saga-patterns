package com.s2.saga.common.test;

import com.s2.saga.common.messaging.JsonCodec;
import tools.jackson.databind.json.JsonMapper;

/** A JsonCodec for unit tests, built on a plain Jackson 3 mapper (no Spring context needed). */
public final class TestJson {

    private TestJson() {
    }

    public static JsonCodec codec() {
        return new JsonCodec(JsonMapper.builder().build());
    }
}
