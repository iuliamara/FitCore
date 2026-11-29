package com.fitcore.dto.business;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/** Per-contract checks avoid changing the established authentication JSON handling. */
public final class StrictScalars {
    private StrictScalars() {}
    public static final class Id extends JsonDeserializer<Long> {
        @Override public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) throw invalid(parser, Long.class);
            return parser.getLongValue();
        }
    }
    public static final class Count extends JsonDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) throw invalid(parser, Integer.class);
            return parser.getIntValue();
        }
    }
    public static final class Amount extends JsonDeserializer<Double> {
        @Override public Double deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.currentToken().isNumeric()) throw invalid(parser, Double.class);
            double value = parser.getDoubleValue();
            if (!Double.isFinite(value)) throw invalid(parser, Double.class);
            return value;
        }
    }
    public static final class Text extends JsonDeserializer<String> {
        @Override public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_STRING) throw invalid(parser, String.class);
            return parser.getText();
        }
    }
    public static final class Time extends JsonDeserializer<LocalDateTime> {
        @Override public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_STRING) throw invalid(parser, LocalDateTime.class);
            try { return LocalDateTime.parse(parser.getText()); }
            catch (DateTimeParseException failure) { throw invalid(parser, LocalDateTime.class); }
        }
    }
    private static MismatchedInputException invalid(JsonParser parser, Class<?> type) {
        return MismatchedInputException.from(parser, type, "Invalid business field type");
    }
}
