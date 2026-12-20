package org.scoreengraver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/** Java library operations whose desktop equivalents are unavailable on older Android releases. */
final class JavaCompat {
    private JavaCompat() {}

    /** The immutable result and nullable element contract of Stream.toList(). */
    static <T> Collector<T, ?, List<T>> immutableList() {
        return Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList);
    }

    static long longExact(BigInteger value) {
        if (value.bitLength() > 63) throw new ArithmeticException("BigInteger out of long range");
        return value.longValue();
    }

    static String replaceAll(Matcher matcher, Function<MatchResult, String> replacement) {
        var result = new StringBuffer();
        matcher.reset();
        while (matcher.find()) matcher.appendReplacement(result, replacement.apply(matcher));
        matcher.appendTail(result);
        return result.toString();
    }

    static byte[] readAtMost(InputStream input, int limit) throws IOException {
        var output = new ByteArrayOutputStream(Math.min(8192, limit));
        byte[] buffer = new byte[Math.min(8192, limit)];
        int remaining = limit;
        while (remaining > 0) {
            int count = input.read(buffer, 0, Math.min(buffer.length, remaining));
            if (count < 0) break;
            if (count == 0) {
                int item = input.read();
                if (item < 0) break;
                output.write(item);
                remaining--;
            } else {
                output.write(buffer, 0, count);
                remaining -= count;
            }
        }
        return output.toByteArray();
    }
}
