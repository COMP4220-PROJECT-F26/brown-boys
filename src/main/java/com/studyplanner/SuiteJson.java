package com.studyplanner;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import java.time.*;
import java.util.function.Function;

/** Date-aware mapper for immutable team models; independent of the AI request/response mapper. */
public final class SuiteJson {
  public static final ObjectMapper JSON = new ObjectMapper();

  static {
    var module = new SimpleModule();
    date(module, LocalDate.class, LocalDate::parse);
    date(module, LocalTime.class, LocalTime::parse);
    date(module, LocalDateTime.class, LocalDateTime::parse);
    date(module, Instant.class, Instant::parse);
    JSON.registerModule(module);
  }

  private static <T> void date(SimpleModule m, Class<T> type, Function<String, T> parse) {
    m.addSerializer(
        type,
        new JsonSerializer<T>() {
          public void serialize(T v, JsonGenerator g, SerializerProvider p) throws IOException {
            g.writeString(v.toString());
          }
        });
    m.addDeserializer(
        type,
        new JsonDeserializer<T>() {
          public T deserialize(JsonParser p, DeserializationContext c) throws IOException {
            return parse.apply(p.getValueAsString());
          }
        });
  }

  private SuiteJson() {}
}
