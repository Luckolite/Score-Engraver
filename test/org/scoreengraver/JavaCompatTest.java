package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class JavaCompatTest {
    static void run() throws Exception {
        var values = Stream.of("a", null, "b").collect(JavaCompat.immutableList());
        TestScores.check(values.equals(Arrays.asList("a", null, "b")), "immutable collector preserves null and order");
        try {
            values.set(0, "c");
            throw new AssertionError("collector returned a modifiable list");
        } catch (UnsupportedOperationException expected) {
            // Stream.toList also returns an unmodifiable list.
        }
        for (long value : new long[]{Long.MIN_VALUE, -1, 0, 1, Long.MAX_VALUE})
            TestScores.check(JavaCompat.longExact(BigInteger.valueOf(value)) == value, "exact long boundary");
        for (var value : new BigInteger[]{BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE),
                BigInteger.valueOf(Long.MIN_VALUE).subtract(BigInteger.ONE)}) {
            try {
                JavaCompat.longExact(value);
                throw new AssertionError("overflow was not rejected");
            } catch (ArithmeticException expected) {
                // The desktop exact conversion rejects the same values.
            }
        }
        var expression = Pattern.compile("(a)(b)");
        String replacement = JavaCompat.replaceAll(expression.matcher("ab xx ab"), match -> "$2$1");
        TestScores.check(replacement.equals("ba xx ba"), "regex replacement keeps group semantics");
        byte[] data = new byte[]{1, 2, 3, 4};
        var stream = new ByteArrayInputStream(data);
        TestScores.check(Arrays.equals(JavaCompat.readAtMost(stream, 2), new byte[]{1, 2}) && stream.read() == 3,
                "bounded read leaves subsequent bytes");
        TestScores.check(Arrays.equals(JavaCompat.readAtMost(new ByteArrayInputStream(data), 8), data),
                "bounded read returns actual data when input ends");
    }
}
