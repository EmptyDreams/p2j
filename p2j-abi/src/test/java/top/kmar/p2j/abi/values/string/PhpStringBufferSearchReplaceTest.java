package top.kmar.p2j.abi.values.string;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PhpStringBufferSearchReplaceTest {

    private static final Field BYTES = field(PhpStringBuffer.class, "bytes");
    private static final Field COUNTER = field(PhpStringBuffer.class, "counter");
    private static final Field BUFFER = field(ByteArrayList.class, "buffer");
    private static final Field SIZE = field(ByteArrayList.class, "size");

    // 用只包含 0 和 255 的短字节串，试遍各种原内容、要找的内容和查找起点。
    // 从前往后找、从后往前找，都应返回正确的位置；找不到时返回 -1。
    // 每次都用逐个位置检查的简单写法算出答案，避免只检查少数手写例子而漏掉问题。
    @Test
    void searchesAllSmallBinaryInputsAgainstIndependentReference() {
        for (int size = 0; size <= 6; ++size) {
            for (int bits = 0; bits < (1 << size); ++bits) {
                byte[] text = binary(size, bits);
                PhpStringBuffer haystack = create(text, 1);
                for (int length = 0; length <= 4; ++length) {
                    for (int patternBits = 0; patternBits < (1 << length); ++patternBits) {
                        byte[] pattern = binary(length, patternBits);
                        PhpStringBuffer needle = create(pattern, 1);
                        assertEquals(referenceIndexOf(text, pattern, 0), haystack.indexOf(needle));
                        assertEquals(referenceLastIndexOf(text, pattern, size), haystack.lastIndexOf(needle));
                        for (int offset = 0; offset <= size; ++offset) {
                            assertEquals(referenceIndexOf(text, pattern, offset), haystack.indexOf(needle, offset));
                            assertEquals(referenceLastIndexOf(text, pattern, offset), haystack.lastIndexOf(needle, offset));
                        }
                    }
                }
            }
        }
    }

    // 在 1023、1024、1025 和 4096 字节的长内容里，查找不同长度的字节串。
    // 要找的内容出现在开头、中间或结尾时，都要找对。
    // 也检查只差最后一个字节，以及原内容全是重复字节的情况，防止漏找或误判。
    // 底层数组不留多余空间，查找时只要多读一个字节就会报错，用来检查有没有越界读取。
    @Test
    void searchesLongBuffersAndAtArrayBoundaries() {
        Random random = new Random(720034);
        for (int size : new int[] {1023, 1024, 1025, 4096}) {
            for (int length : new int[] {1, 2, 3, 8, 9, 10, 32}) {
                for (int attempt = 0; attempt < 12; ++attempt) {
                    byte[] text = new byte[size];
                    byte[] pattern = new byte[length];
                    random.nextBytes(text);
                    random.nextBytes(pattern);
                    int first = attempt % 2 == 0 ? 0 : random.nextInt(size - length + 1);
                    System.arraycopy(pattern, 0, text, first, length);
                    System.arraycopy(pattern, 0, text, size - length, length);
                    // Use exact-sized arrays here, so look-ahead outside the logical range also fails physically.
                    PhpStringBuffer haystack = createExact(text, 1);
                    PhpStringBuffer needle = createExact(pattern, 1);
                    for (int offset : new int[] {0, first, size / 2, size - length, size - 1, size}) {
                        assertEquals(referenceIndexOf(text, pattern, offset), haystack.indexOf(needle, offset));
                        assertEquals(referenceLastIndexOf(text, pattern, offset), haystack.lastIndexOf(needle, offset));
                    }
                    pattern[length - 1] ^= (byte) 0xff;
                    needle = createExact(pattern, 1);
                    assertEquals(referenceIndexOf(text, pattern, 0), haystack.indexOf(needle));
                    assertEquals(referenceLastIndexOf(text, pattern, size), haystack.lastIndexOf(needle));
                }
            }
        }

        byte[] repeated = new byte[4096];
        byte[] pattern = new byte[32];
        Arrays.fill(repeated, (byte) 0xff);
        Arrays.fill(pattern, (byte) 0xff);
        pattern[31] = 0;
        assertEquals(-1, createExact(repeated, 1).indexOf(createExact(pattern, 1)));
        assertEquals(-1, createExact(repeated, 1).lastIndexOf(createExact(pattern, 1)));
        pattern[31] = (byte) 0xff;
        assertEquals(0, createExact(repeated, 1).indexOf(createExact(pattern, 1)));
        assertEquals(4064, createExact(repeated, 1).lastIndexOf(createExact(pattern, 1)));
    }

    // 缓冲区实际只存了两个字节，后面预留空间里的数据不能被查找到。
    // 查找位置小于 0 或大于内容长度时，应抛出 IndexOutOfBoundsException。
    // 要找的内容传入 Java null 时，应抛出 NullPointerException。
    // 在空字符串里查找空字符串，也应返回 -1，表示没有找到。
    @Test
    void searchesOnlyEffectiveBytesAndRejectsInvalidOffsets() {
        PhpStringBuffer haystack = create(new byte[] {1, 2}, 1);
        PhpStringBuffer unusedByte = create(new byte[] {0x5a}, 1);
        assertEquals(-1, haystack.indexOf(unusedByte));
        assertEquals(-1, haystack.lastIndexOf(unusedByte));
        for (int offset : new int[] {-1, 3, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            assertThrows(IndexOutOfBoundsException.class, () -> haystack.indexOf(unusedByte, offset));
            assertThrows(IndexOutOfBoundsException.class, () -> haystack.lastIndexOf(unusedByte, offset));
        }
        assertThrows(NullPointerException.class, () -> haystack.indexOf(null));
        assertThrows(NullPointerException.class, () -> haystack.lastIndexOf(null));
        assertEquals(-1, PhpStringBuffer.EMPTY_BUFFER.indexOf(PhpStringBuffer.EMPTY_BUFFER));
        assertEquals(-1, PhpStringBuffer.EMPTY_BUFFER.lastIndexOf(PhpStringBuffer.EMPTY_BUFFER));
    }

    // 用只包含 0 和 255 的短字节串，试遍各种原内容、要找的内容和替换进去的内容。
    // 替换后的内容和替换次数，都要与逐个匹配、逐段拼接的简单写法算出的答案一致。
    // 保留原串时先增加一份引用，同时覆盖独占缓冲区的复用。
    // 返回结果始终持有一份引用。
    @Test
    void replacesAllSmallBinaryInputsAgainstIndependentReference() throws Exception {
        for (int size = 0; size <= 5; ++size) {
            for (int bits = 0; bits < (1 << size); ++bits) {
                byte[] text = binary(size, bits);
                for (int length = 0; length <= 4; ++length) {
                    for (int patternBits = 0; patternBits < (1 << length); ++patternBits) {
                        byte[] pattern = binary(length, patternBits);
                        for (int replacementSize = 0; replacementSize <= 3; ++replacementSize) {
                            for (int replacementBits = 0; replacementBits < (1 << replacementSize); ++replacementBits) {
                                byte[] replacement = binary(replacementSize, replacementBits);
                                for (boolean preserveInput : new boolean[] {false, true}) {
                                    verifyReplacement(text, pattern, replacement, preserveInput, false, false);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 在一段 4096 字节的内容里，把要找的字节串放在开头、中间和结尾，再一次性全部替换。
    // 分别用空内容、更短、等长和更长的内容替换，检查最终内容和替换次数。
    // 共享时保留原缓冲区的有效字节和底层存储。
    @Test
    void replacesLongPatternsAtMultiplePositions() throws Exception {
        Random random = new Random(7299);
        for (int length : new int[] {8, 9, 10, 32}) {
            byte[] pattern = new byte[length];
            random.nextBytes(pattern);
            byte[] text = new byte[4096];
            random.nextBytes(text);
            for (int index : new int[] {0, 1000, 2000, 4096 - length}) {
                System.arraycopy(pattern, 0, text, index, length);
            }
            for (int replacementSize : new int[] {0, 1, length - 1, length, length + 1}) {
                byte[] replacement = new byte[replacementSize];
                random.nextBytes(replacement);
                for (boolean preserveInput : new boolean[] {false, true}) {
                    verifyReplacement(text, pattern, replacement, preserveInput, false, false);
                }
            }
        }
    }

    @Test
    void insertsIntoExclusiveAndSharedBuffersIncludingSelf() throws Exception {
        for (int counter : new int[] {1, 2}) {
            for (boolean spareCapacity : new boolean[] {false, true}) {
                PhpStringBuffer target = spareCapacity ? create(ascii("abc"), counter) : createExact(ascii("abc"), counter);
                byte[] original = storage(target);
                PhpStringBuffer result = target.insert(target, 1);
                assertArrayEquals(ascii("aabcbc"), contents(result));
                assertEquals(counter == 1, target == result);
                assertEquals(counter == 1 && spareCapacity, original == storage(result));
                assertEquals(counter, COUNTER.getInt(target));
                assertEquals(1, COUNTER.getInt(result));
                if (counter == 2) {
                    assertArrayEquals(ascii("abc"), contents(target));
                    assertSame(original, storage(target));
                }
            }
        }
    }

    @Test
    void overwritesOverlappingBytesAndDetachesSharedWrites() throws Exception {
        PhpStringBuffer target = create(ascii("abcde"), 1);
        byte[] original = storage(target);
        assertSame(target, target.set(1, original, 0, 4));
        assertSame(original, storage(target));
        assertArrayEquals(ascii("aabcd"), contents(target));
        target.share();
        PhpStringBuffer changed = target.set(1, ascii("XYZ"));
        assertNotSame(target, changed);
        assertArrayEquals(ascii("aXYZd"), contents(changed));
        assertArrayEquals(ascii("aabcd"), contents(target));
        assertThrows(IndexOutOfBoundsException.class, () -> target.set(4, ascii("XY")));
        assertThrows(IndexOutOfBoundsException.class, () -> target.insert(changed, 6));
        assertEquals(2, COUNTER.getInt(target));
        assertSame(original, storage(target));
    }

    @Test
    void growingReplacementReusesSpareCapacity() throws Exception {
        PhpStringBuffer target = create(ascii("abab"), 1);
        byte[] originalStorage = storage(target);
        PhpStringBuffer.ReplaceResult result = target.replaceAllWithCount(
                create(ascii("a"), 1), create(ascii("XYZ"), 1));
        assertSame(target, result.buffer());
        assertSame(originalStorage, storage(target));
        assertArrayEquals(ascii("XYZbXYZb"), contents(result.buffer()));
        assertEquals(2, result.count());
        result.buffer().release();
        assertEquals(1, COUNTER.getInt(target));
    }

    @Test
    void shrinkingReplacementReleasesExcessCapacity() throws Exception {
        PhpStringBuffer target = new PhpStringBuffer(Arrays.copyOf(ascii("abba"), 8192), 4);
        PhpStringBuffer.ReplaceResult result = target.replaceAllWithCount(
                create(ascii("b"), 1), PhpStringBuffer.EMPTY_BUFFER);
        assertSame(target, result.buffer());
        assertEquals(2, result.count());
        assertArrayEquals(ascii("aa"), storage(target));
        result.buffer().release();
        assertEquals(1, COUNTER.getInt(target));
    }

    @Test
    void growingReplacementPreservesInputSharedAsReplacement() throws Exception {
        PhpStringBuffer target = create(ascii("baba"), 1);
        byte[] originalStorage = storage(target);
        PhpStringBuffer needle = create(ascii("a"), 1);
        PhpStringBuffer.ReplaceResult result;
        target.share();
        try {
            result = target.replaceAllWithCount(needle, target);
        } finally {
            target.release();
        }
        assertNotSame(target, result.buffer());
        assertSame(originalStorage, storage(target));
        assertArrayEquals(ascii("baba"), contents(target));
        assertArrayEquals(ascii("bbababbaba"), contents(result.buffer()));
        assertEquals(2, result.count());
        result.buffer().release();
    }

    // "aaa" 中把 "aa" 换成 "b"，只换一次，得到 "ba"；不能再使用与前一次重叠的匹配。
    // "aaa" 中把 "a" 换成 "aa"，得到六个 "a"；不能继续替换刚插入的 "a"，导致越换越长。
    // 从 "ababa" 删除 "aba" 后应剩下 "ba"，也只能算替换了一次。
    // "aaaa" 中把 "aa" 换成相同的 "aa"，内容虽然没变，仍要记录替换了两次。
    // 分两次调用先把 "A" 换成 "B"、再把 "B" 换成 "C"，最终应得到 "C"。
    @Test
    void replacementDoesNotReprocessInsertedBytesOrOverlappingMatches() {
        PhpStringBuffer.ReplaceResult result = create(ascii("aaa"), 1)
                .replaceAllWithCount(create(ascii("aa"), 1), create(ascii("b"), 1));
        assertArrayEquals(ascii("ba"), contents(result.buffer()));
        assertEquals(1, result.count());

        result = create(ascii("aaa"), 1)
                .replaceAllWithCount(create(ascii("a"), 1), create(ascii("aa"), 1));
        assertArrayEquals(ascii("aaaaaa"), contents(result.buffer()));
        assertEquals(3, result.count());

        result = create(ascii("ababa"), 1)
                .replaceAllWithCount(create(ascii("aba"), 1), create(ascii(""), 1));
        assertArrayEquals(ascii("ba"), contents(result.buffer()));
        assertEquals(1, result.count());

        result = create(ascii("aaaa"), 1)
                .replaceAllWithCount(create(ascii("aa"), 1), create(ascii("aa"), 1));
        assertArrayEquals(ascii("aaaa"), contents(result.buffer()));
        assertEquals(2, result.count());

        // Successive PHP search-array entries can replace a preceding entry's inserted data.
        PhpStringBuffer value = create(ascii("A"), 1);
        PhpStringBuffer replacement = create(ascii("B"), 1);
        PhpStringBuffer next = value.replaceAll(create(ascii("A"), 1), replacement);
        value.release();
        replacement.release();
        value = next;
        replacement = create(ascii("C"), 1);
        next = value.replaceAll(create(ascii("B"), 1), replacement);
        value.release();
        replacement.release();
        assertArrayEquals(ascii("C"), contents(next));
        next.release();
    }

    // 把目标缓冲区本身拿来当“要找的内容”或“替换进去的内容”，甚至两者都用它，替换也不能出错。
    // 例如，把整个 "aaaa" 换成 "XY"；或把 "ababa" 中的每个 "a" 换成替换前的整个 "ababa"。
    // 检查最终内容和替换次数，确保不会一边修改目标，一边把后面还要读取的内容弄坏。
    // 缓冲区被多处共用时，原内容也要保留。
    @Test
    void replacementHandlesAliasedNeedleAndReplacement() throws Exception {
        verifyReplacement(ascii("baba"), ascii("a"), ascii("baba"), false, false, true);
        for (byte[] text : new byte[][] {ascii("a"), ascii("aaaa"), ascii("ababa"), {0, -1, 0}}) {
            verifyReplacement(text, text, ascii("XY"), true, true, false);
            verifyReplacement(text, new byte[] {text[0]}, text, true, false, true);
            verifyReplacement(text, new byte[] {text[0]}, text, false, false, true);
            verifyReplacement(text, text, text, true, true, true);
        }
    }

    // 把起点（含）到终点（不含）之间的内容换掉，试遍短字符串里的所有合法区间。
    // 起点和终点相同表示插入，替换内容为空表示删除；也检查拿整个原字符串当替换内容的情况。
    // 缓冲区只有当前一处使用时直接修改它；被多处共用时返回新缓冲区，保留原内容。
    // 替换内容来自另一个缓冲区时，那个缓冲区也不能被顺带改掉。
    @Test
    void replacesRangesIncludingInsertionsDeletionsAndSelfReplacement() throws Exception {
        for (int size = 0; size <= 8; ++size) {
            byte[] text = binary(size, 0x55);
            for (int from = 0; from <= size; ++from) {
                for (int to = from; to <= size; ++to) {
                    for (byte[] replacement : new byte[][] {new byte[0], {1}, {0, -1, 2, 3}, text}) {
                        for (int counter : new int[] {1, 2}) {
                            for (boolean self : new boolean[] {false, true}) {
                                PhpStringBuffer target = create(text, counter);
                                PhpStringBuffer source = self ? target : create(replacement, 1);
                                byte[] added = self ? text : replacement;
                                byte[] expected = referenceRange(text, from, to, added);
                                byte[] originalStorage = storage(target);
                                PhpStringBuffer result = target.replaceRange(from, to, source);
                                assertArrayEquals(expected, contents(result));
                                assertEquals(counter == 1, result == target);
                                assertEquals(1, COUNTER.getInt(result));
                                assertEquals(counter, COUNTER.getInt(target));
                                if (counter != 1) {
                                    assertArrayEquals(text, contents(target));
                                    assertSame(originalStorage, storage(target));
                                    assertNotSame(originalStorage, storage(result));
                                }
                                if (!self) assertArrayEquals(replacement, contents(source));
                            }
                        }
                    }
                }
            }
        }
    }

    // 替换区间的起点为负数、终点在起点前面或超过内容长度时，应报错。
    // 要找的内容或替换内容传入 Java null 时，也应报错。
    // 用伪造的超长替换内容，检查替换后长度超出存储上限时会抛出 OutOfMemoryError，无需真的申请巨量内存。
    // 上述操作失败后，原内容、存数据的数组，以及记录有多少处共用它的计数，都必须保持不变。
    @Test
    void replacementValidatesArgumentsAndLengthOverflowBeforeMutation() throws Exception {
        for (int counter : new int[] {1, 2}) {
            byte[] text = ascii("aa");
            PhpStringBuffer target = create(text, counter);
            PhpStringBuffer needle = create(ascii("a"), 1);
            PhpStringBuffer replacement = create(ascii("b"), 1);
            byte[] originalStorage = storage(target);
            for (int[] range : new int[][] {{-1, 1}, {2, 1}, {0, 3}, {Integer.MIN_VALUE, 0}, {0, Integer.MAX_VALUE}}) {
                assertThrows(IndexOutOfBoundsException.class, () -> target.replaceRange(range[0], range[1], replacement));
            }
            assertThrows(NullPointerException.class, () -> target.replaceAll(null, replacement));
            assertThrows(NullPointerException.class, () -> target.replaceAll(needle, null));
            //noinspection DataFlowIssue
            assertThrows(NullPointerException.class, () -> target.replaceRange(0, 1, null));
            // Model a huge replacement length without allocating multi-gigabyte arrays.
            SIZE.setInt(BYTES.get(replacement), Integer.MAX_VALUE);
            assertThrows(OutOfMemoryError.class, () -> target.replaceAll(needle, replacement));
            assertThrows(OutOfMemoryError.class, () -> target.replaceRange(0, 0, replacement));
            assertArrayEquals(text, contents(target));
            assertSame(originalStorage, storage(target));
            assertEquals(counter, COUNTER.getInt(target));
        }
    }

    // 把空字符串当作要找的内容，不做任何替换，直接返回原缓冲区。
    // 空字符串里找不到 "x"，也应原样返回。
    // 向大家共用的空缓冲区插入 "abc" 时，应返回一个存着 "abc" 的新缓冲区。
    // 原来的空缓冲区仍为空，共用它的计数也不变，避免影响其他使用它的地方。
    @Test
    void emptySearchIsANoOpAndSharedEmptySingletonIsPreserved() throws Exception {
        PhpStringBuffer empty = PhpStringBuffer.EMPTY_BUFFER;
        PhpStringBuffer value = create(ascii("abc"), 1);
        PhpStringBuffer unchanged = value.replaceAll(empty, create(ascii("x"), 1));
        assertSame(value, unchanged);
        unchanged.release();
        assertEquals(1, COUNTER.getInt(value));
        unchanged = empty.replaceAll(create(ascii("x"), 1), value);
        assertSame(empty, unchanged);
        unchanged.release();
        PhpStringBuffer result = empty.replaceRange(0, 0, value);
        assertNotSame(empty, result);
        assertArrayEquals(ascii("abc"), contents(result));
        assertTrue(empty.isEmpty());
        assertEquals(2, COUNTER.getInt(empty));
    }

    private static void verifyReplacement(byte[] text, byte[] pattern, byte[] replacement,
                                          boolean preserveInput, boolean needleAlias, boolean replacementAlias) throws Exception {
        PhpStringBuffer target = create(text, 1);
        if (preserveInput) {
            target.share();
        }
        PhpStringBuffer needle = needleAlias ? target : create(pattern, 1);
        PhpStringBuffer source = replacementAlias ? target : create(replacement, 1);
        byte[] originalStorage = storage(target);
        ReferenceResult expected = referenceReplace(text, pattern, replacement);
        PhpStringBuffer.ReplaceResult actual = target.replaceAllWithCount(needle, source);
        PhpStringBuffer result = actual.buffer();
        assertEquals(expected.count(), actual.count());
        assertArrayEquals(expected.bytes(), contents(result));
        if (preserveInput || expected.count() == 0 || pattern.length == text.length) {
            assertArrayEquals(text, contents(target));
            assertSame(originalStorage, storage(target));
        }
        if (expected.count() == 0) {
            assertSame(target, result);
        } else if (pattern.length == text.length) {
            assertSame(source, result);
        } else if (!preserveInput) {
            assertSame(target, result);
        } else {
            assertNotSame(target, result);
            assertNotSame(source, result);
            assertNotSame(originalStorage, storage(result));
            assertEquals(1, COUNTER.getInt(result));
        }
        if (!needleAlias) assertArrayEquals(pattern, contents(needle));
        assertEquals((preserveInput ? 2 : 1) + (result == target ? 1 : 0), COUNTER.getInt(target));
        if (!replacementAlias) {
            assertArrayEquals(replacement, contents(source));
            assertEquals(result == source ? 2 : 1, COUNTER.getInt(source));
        }
        if ((result == target || result == source) && !result.isEmpty()) {
            byte first = result.get(0);
            PhpStringBuffer changed = result.set(0, (byte) ~first);
            assertNotSame(result, changed);
            assertEquals((byte) ~first, changed.get(0));
            assertEquals(first, result.get(0));
            changed.release();
        }
        result.release();
        if (preserveInput) {
            target.release();
        }
        assertEquals(1, COUNTER.getInt(target));
        if (!replacementAlias) assertEquals(1, COUNTER.getInt(source));
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static PhpStringBuffer create(byte[] data, int counter) {
        byte[] bytes = Arrays.copyOf(data, data.length + 7);
        Arrays.fill(bytes, data.length, bytes.length, (byte) 0x5a);
        PhpStringBuffer value = new PhpStringBuffer(bytes, data.length);
        return counter == 1 ? value : value.share();
    }

    private static PhpStringBuffer createExact(byte[] data, int counter) {
        PhpStringBuffer value = new PhpStringBuffer(data.clone());
        return counter == 1 ? value : value.share();
    }

    private static byte[] storage(PhpStringBuffer value) throws Exception {
        return (byte[]) BUFFER.get(BYTES.get(value));
    }

    private static byte[] contents(PhpStringBuffer value) {
        byte[] bytes = new byte[value.size()];
        for (int i = 0; i < bytes.length; ++i) bytes[i] = value.get(i);
        return bytes;
    }

    private static byte[] binary(int length, int bits) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; ++i) bytes[i] = (bits & (1 << i)) == 0 ? 0 : (byte) 0xff;
        return bytes;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static boolean matches(byte[] text, byte[] pattern, int position) {
        for (int i = 0; i < pattern.length; ++i) {
            if (text[position + i] != pattern[i]) return false;
        }
        return true;
    }

    private static int referenceIndexOf(byte[] text, byte[] pattern, int from) {
        if (pattern.length == 0) return -1;
        for (int position = from; position <= text.length - pattern.length; ++position) {
            if (matches(text, pattern, position)) return position;
        }
        return -1;
    }

    private static int referenceLastIndexOf(byte[] text, byte[] pattern, int from) {
        if (pattern.length == 0) return -1;
        for (int position = Math.min(from, text.length - pattern.length); position >= 0; --position) {
            if (matches(text, pattern, position)) return position;
        }
        return -1;
    }

    private static ReferenceResult referenceReplace(byte[] text, byte[] pattern, byte[] replacement) {
        if (pattern.length == 0) return new ReferenceResult(text.clone(), 0);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int count = 0;
        for (int position = 0; position < text.length;) {
            if (pattern.length <= text.length - position && matches(text, pattern, position)) {
                output.writeBytes(replacement);
                position += pattern.length;
                ++count;
            } else {
                output.write(text[position++]);
            }
        }
        return new ReferenceResult(output.toByteArray(), count);
    }

    private static byte[] referenceRange(byte[] text, int from, int to, byte[] replacement) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(text, 0, from);
        output.writeBytes(replacement);
        output.write(text, to, text.length - to);
        return output.toByteArray();
    }

    private record ReferenceResult(byte[] bytes, int count) {
    }

}