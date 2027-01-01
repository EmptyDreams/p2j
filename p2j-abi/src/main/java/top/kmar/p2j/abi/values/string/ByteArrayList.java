/*
 * Replacement behavior reference: PHP 8.5.13, ext/standard/string.c
 * (php_str_to_str_ex, str_replace, substr_replace).
 * https://github.com/php/php-src/blob/php-8.5.13/ext/standard/string.c
 * Copyright (c) 1997-2018 The PHP Group.
 * Authors: Rasmus Lerdorf, Stig Sæther Bakken, Zeev Suraski.
 * Translated portions are subject to the PHP License, version 3.01.
 * See src/main/resources/META-INF/php/LICENSE.PHP and NOTICE.
 */
package top.kmar.p2j.abi.values.string;

import top.kmar.p2j.abi.utils.MathUtils;

import java.util.Arrays;
import java.util.Objects;

/**
 * 可变字节序列。只访问有效长度内的数据，预留容量供后续写入使用。
 * 批量操作将结果直接写入当前对象，允许源序列就是当前对象。
 */
final class ByteArrayList {

    private static final byte[] EMPTY_BYTES = new byte[0];

    private byte[] buffer;
    private int size;

    ByteArrayList() {
        this(EMPTY_BYTES, 0);
    }

    /** 接管数组，只有前 size 个字节属于序列。 */
    ByteArrayList(byte[] buffer, int size) {
        Objects.checkFromIndexSize(0, size, buffer.length);
        this.buffer = buffer;
        this.size = size;
    }

    /** @return 有效字节数，不包含预留容量。 */
    int size() {
        return size;
    }

    /** @return 当前二进制序列是否为空。 */
    boolean isEmpty() {
        return size == 0;
    }

    int compareBytes(ByteArrayList other) {
        return Integer.signum(Arrays.compareUnsigned(buffer, 0, size, other.buffer, 0, other.size));
    }

    /**
     * 读取指定下标的字节。
     * @param index 要读取的位置，范围为 [0, size)
     * @return 指定位置的字节
     */
    byte get(int index) {
        return buffer[Objects.checkIndex(index, size)];
    }

    byte[] toByteArray() {
        return Arrays.copyOf(buffer, size);
    }

    /**
     * 从指定位置开始正向搜索。
     * @param needle 要搜索的字节序列
     * @param fromIndex 搜索起始位置，范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int indexOf(ByteArrayList needle, int fromIndex) {
        Objects.requireNonNull(needle, "needle");
        if (fromIndex < 0 || fromIndex > size) {
            throw new IndexOutOfBoundsException("index: " + fromIndex + ", size: " + size);
        }
        return indexOf(needle, fromIndex, size);
    }

    private int indexOf(ByteArrayList needle, int fromIndex, int endIndex) {
        if (needle.isEmpty()) {
            return -1;
        }
        int last = endIndex - needle.size;
        for (int index = fromIndex; index <= last; ++index) {
            if (matchesAt(needle, index)) {
                return index;
            }
        }
        return -1;
    }

    /**
     * 从指定位置开始反向搜索。
     * @param needle 要搜索的字节序列
     * @param fromIndex 匹配起始下标的上界（包含），范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int lastIndexOf(ByteArrayList needle, int fromIndex) {
        Objects.requireNonNull(needle, "needle");
        if (fromIndex < 0 || fromIndex > size) {
            throw new IndexOutOfBoundsException("index: " + fromIndex + ", size: " + size);
        }
        if (needle.isEmpty()) {
            return -1;
        }
        for (int index = Math.min(fromIndex, size - needle.size); index >= 0; --index) {
            if (matchesAt(needle, index)) {
                return index;
            }
        }
        return -1;
    }

    private boolean matchesAt(ByteArrayList needle, int index) {
        return buffer[index] == needle.buffer[0]
                && Arrays.equals(buffer, index, index + needle.size, needle.buffer, 0, needle.size);
    }

    void setFrom(ByteArrayList source, int index, byte value) {
        Objects.checkIndex(index, source.size);
        copyFromIfNeeded(source);
        buffer[index] = value;
    }

    void setFrom(ByteArrayList source, int index, byte[] values, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, values.length);
        Objects.checkFromIndexSize(index, length, source.size);
        copyFromIfNeeded(source);
        System.arraycopy(values, offset, buffer, index, length);
    }

    private void copyFromIfNeeded(ByteArrayList source) {
        if (this != source) {
            buffer = source.buffer.clone();
            size = source.size;
        }
    }

    /** 插入时保留已有容量，扩容时总容量至少为 16 字节。 */
    void insertFrom(ByteArrayList source, int index, ByteArrayList other) {
        Objects.checkFromToIndex(index, index, source.size);
        int newSize = replacementSize(source.size, 1, 0, other.size);
        int capacity = source.buffer.length;
        if (newSize > capacity) {
            int preferred = MathUtils.increaseByHalf(capacity);
            capacity = MathUtils.max(newSize, preferred < 0 ? Integer.MAX_VALUE : preferred, 16);
        }
        byte[] target = this == source && capacity == buffer.length ? buffer : new byte[capacity];
        writeRange(source, index, index, other, target, newSize);
    }

    /** 将 source 的 [from, to) 替换为 replacement。 */
    void replaceRangeFrom(ByteArrayList source, int from, int to, ByteArrayList replacement) {
        Objects.checkFromToIndex(from, to, source.size);
        int newSize = replacementSize(source.size, 1, to - from, replacement.size);
        writeRange(source, from, to, replacement, replacementBuffer(newSize), newSize);
    }

    private void writeRange(ByteArrayList source, int from, int to, ByteArrayList replacement,
                            byte[] target, int newSize) {
        if (target != source.buffer) {
            System.arraycopy(source.buffer, 0, target, 0, from);
        }
        // 先移动后缀。用原串自身替换时，后缀的目标位置在原串末尾或之后。
        System.arraycopy(source.buffer, to, target, from + replacement.size, source.size - to);
        System.arraycopy(replacement.buffer, 0, target, from, replacement.size);
        buffer = target;
        size = newSize;
    }

    /**
     * 从已找到的 firstMatch 开始，替换 source 中所有不重叠的匹配，返回替换次数。
     * needle 非空，且 firstMatch 是 source.indexOf(needle, 0) 的非负结果。
     */
    int replaceAllFrom(ByteArrayList source, ByteArrayList needle, ByteArrayList replacement, int firstMatch) {
        if (needle.size == replacement.size) {
            byte[] target = replacementBuffer(source.size);
            if (target != source.buffer) {
                System.arraycopy(source.buffer, 0, target, 0, source.size);
            }
            int count = 0;
            for (int match = firstMatch; match >= 0; match = source.indexOf(needle, match + needle.size)) {
                System.arraycopy(replacement.buffer, 0, target, match, needle.size);
                ++count;
            }
            buffer = target;
            size = source.size;
            return count;
        }

        int count = 0;
        for (int match = firstMatch; match >= 0; match = source.indexOf(needle, match + needle.size)) {
            ++count;
        }
        int newSize = replacementSize(source.size, count, needle.size, replacement.size);
        // 替换内容可能就是原串，写入期间要保留它的原始字节。
        byte[] target = this == replacement ? new byte[newSize] : replacementBuffer(newSize);
        int read = 0;
        if (target == source.buffer && newSize > source.size) {
            // 原地扩写时先右移，避免覆盖尚未读取的内容。
            read = newSize - source.size;
            System.arraycopy(source.buffer, 0, target, read, source.size);
        }
        int end = read + source.size;
        int write = 0;
        for (int match = firstMatch + read; match >= 0; match = source.indexOf(needle, read, end)) {
            int unchanged = match - read;
            System.arraycopy(source.buffer, read, target, write, unchanged);
            write += unchanged;
            System.arraycopy(replacement.buffer, 0, target, write, replacement.size);
            write += replacement.size;
            read = match + needle.size;
        }
        System.arraycopy(source.buffer, read, target, write, end - read);
        buffer = target;
        size = newSize;
        return count;
    }

    /** 容量不足或缩短后会闲置超过一半且超过 4 KiB 时，按结果长度重新分配。 */
    private byte[] replacementBuffer(int newSize) {
        int capacity = buffer.length;
        if (newSize > capacity || (newSize < capacity / 2 && capacity - newSize > 4096)) {
            return new byte[newSize];
        }
        return buffer;
    }

    private static int replacementSize(int size, int count, int needleSize, int replacementSize) {
        long result = size + (long) count * (replacementSize - needleSize);
        if (result < 0 || result > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Required string length is too large");
        }
        return (int) result;
    }

}
