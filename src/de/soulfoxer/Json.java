// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** JSON reader for scenario files and the bundled world map. */
final class Json {
    private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
    private final String input;
    private int index;

    private Json(String input) {
        this.input = input.startsWith("\uFEFF") ? input.substring(1) : input;
    }

    static String readResource(String name) throws IOException {
        try (var stream = Json.class.getResourceAsStream(name)) {
            if (stream == null) {
                throw new IOException("Mitgelieferte Datei fehlt: " + name);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static Object parse(String input) {
        Json reader = new Json(input);
        Object value = reader.value(0);
        reader.whitespace();
        if (reader.index != reader.input.length()) {
            throw reader.invalid();
        }
        return value;
    }

    private Object value(int depth) {
        whitespace();
        if (depth > 64 || index == input.length()) {
            throw invalid();
        }
        return switch (input.charAt(index)) {
            case '{' -> object(depth + 1);
            case '[' -> array(depth + 1);
            case '"' -> string();
            case 't' -> literal("true", true);
            case 'f' -> literal("false", false);
            case 'n' -> literal("null", null);
            default -> number();
        };
    }

    private Map<String, Object> object(int depth) {
        index++;
        Map<String, Object> result = new LinkedHashMap<>();
        if (take('}')) {
            return result;
        }
        do {
            whitespace();
            String key = string();
            if (!take(':') || result.containsKey(key)) {
                throw invalid();
            }
            result.put(key, value(depth));
        } while (take(','));
        if (!take('}')) {
            throw invalid();
        }
        return result;
    }

    private List<Object> array(int depth) {
        index++;
        List<Object> result = new ArrayList<>();
        if (take(']')) {
            return result;
        }
        do {
            result.add(value(depth));
        } while (take(','));
        if (!take(']')) {
            throw invalid();
        }
        return result;
    }

    private String string() {
        if (index == input.length() || input.charAt(index++) != '"') {
            throw invalid();
        }
        StringBuilder text = new StringBuilder();
        while (index < input.length()) {
            char character = input.charAt(index++);
            if (character == '"') {
                return text.toString();
            }
            if (character < 32) {
                throw invalid();
            }
            if (character != '\\') {
                text.append(character);
                continue;
            }
            if (index == input.length()) {
                throw invalid();
            }
            text.append(switch (input.charAt(index++)) {
                case '"' -> '"';
                case '\\' -> '\\';
                case '/' -> '/';
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case 'u' -> unicode();
                default -> throw invalid();
            });
        }
        throw invalid();
    }

    private char unicode() {
        if (index + 4 > input.length()) {
            throw invalid();
        }
        int code = 0;
        for (int end = index + 4; index < end; index++) {
            int digit = Character.digit(input.charAt(index), 16);
            if (digit < 0) {
                throw invalid();
            }
            code = code * 16 + digit;
        }
        return (char) code;
    }

    private Number number() {
        var matcher = NUMBER.matcher(input).region(index, input.length());
        if (!matcher.lookingAt()) {
            throw invalid();
        }
        index = matcher.end();
        String token = matcher.group();
        if (token.indexOf('.') < 0 && token.indexOf('e') < 0 && token.indexOf('E') < 0) {
            try {
                return Long.parseLong(token);
            } catch (NumberFormatException ignored) {
                // Large JSON numbers are still parsed and then checked by the field validator.
            }
        }
        return Double.parseDouble(token);
    }

    private Object literal(String keyword, Object value) {
        if (!input.startsWith(keyword, index)) {
            throw invalid();
        }
        index += keyword.length();
        return value;
    }

    private boolean take(char expected) {
        whitespace();
        if (index < input.length() && input.charAt(index) == expected) {
            index++;
            return true;
        }
        return false;
    }

    private void whitespace() {
        while (index < input.length() && " \t\r\n".indexOf(input.charAt(index)) >= 0) {
            index++;
        }
    }

    private IllegalArgumentException invalid() {
        return new IllegalArgumentException("Ungültiges JSON an Zeichen " + (index + 1) + ".");
    }
}
