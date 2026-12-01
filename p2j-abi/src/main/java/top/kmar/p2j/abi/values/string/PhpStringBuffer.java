/*
 * Replacement routines translated from PHP 7.2 (php-7.2.34),
 * ext/standard/string.c: php_char_to_str_ex, php_str_to_str_ex, substr_replace.
 * https://github.com/php/php-src/blob/php-7.2.34/ext/standard/string.c
 * Copyright (c) 1997-2018 The PHP Group.
 * Authors: Rasmus Lerdorf, Stig Sæther Bakken, Zeev Suraski.
 * Translated portions are subject to the PHP License, version 3.01.
 * See src/main/resources/META-INF/php-7.2/LICENSE.PHP and NOTICE.
 */
package top.kmar.p2j.abi.values.string;

import top.kmar.p2j.abi.utils.MathUtils;

import java.util.Arrays;
import java.util.Objects;

class PhpStringBuffer {

    private static final byte[] EMPTY_BYTES = new byte[0];
    static final PhpStringBuffer EMPTY_BUFFER = new PhpStringBuffer().share();

    private int size = 0;
    private byte[] buffer;
    private int counter = 1;

    PhpStringBuffer() {
        buffer = EMPTY_BYTES;
    }

    PhpStringBuffer(byte[] bytes) {
        buffer = bytes;
        size = bytes.length;
    }

    /** @return 有效字节数，不包含预留容量。 */
    int size() {
        return size;
    }

    /** @return 当前二进制序列是否为空。 */
    boolean isEmpty() {
        return size == 0;
    }

    /**
     * 读取指定下标的字节。
     * @param index 要读取的位置，范围为 [0, size)
     * @return 指定位置的字节
     */
    byte get(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index: " + index + ", size: " + size);
        }
        return buffer[index];
    }

    /**
     * 搜索模式的首次出现位置。
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int indexOf(PhpStringBuffer needle) {
        return indexOf(needle, 0);
    }

    /**
     * 从指定位置开始正向搜索，底层算法翻译自 PHP 7.2 的 zend_memnstr。
     * @param needle 要搜索的字节序列
     * @param fromIndex 搜索起始位置，范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int indexOf(PhpStringBuffer needle, int fromIndex) {
        Objects.requireNonNull(needle, "needle");
        if (fromIndex < 0 || fromIndex > size) {
            throw new IndexOutOfBoundsException("index: " + fromIndex + ", size: " + size);
        }
        return new PhpStringSearch(needle.buffer, needle.size).indexOf(buffer, fromIndex, size);
    }

    /**
     * 搜索模式的最后出现位置。
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int lastIndexOf(PhpStringBuffer needle) {
        return lastIndexOf(needle, size);
    }

    /**
     * 反向搜索，底层算法翻译自 PHP 7.2 的 zend_memnrstr。
     * @param needle 要搜索的字节序列
     * @param fromIndex 匹配起始下标的上界（包含），范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int lastIndexOf(PhpStringBuffer needle, int fromIndex) {
        Objects.requireNonNull(needle, "needle");
        if (fromIndex < 0 || fromIndex > size) {
            throw new IndexOutOfBoundsException("index: " + fromIndex + ", size: " + size);
        }
        int end = fromIndex + Math.min(needle.size, size - fromIndex);
        return new PhpStringSearch(needle.buffer, needle.size).lastIndexOf(buffer, 0, end);
    }

    /**
     * 向二进制序列指定位置插入一段二进制数据。
     * @param other 要插入的数据
     * @param index 插入位置，插入后将会使 >= index 的数据向右移动
     * @return 当仅有一处引用当前对象且长度允许原地修改时，会进行原地修改并返回自身，否则返回一个新对象。
     */
    PhpStringBuffer insert(PhpStringBuffer other, int index) {
        if (index < 0 || index > size) {
            throw new IndexOutOfBoundsException("index: " + index + ", size: " + size);
        }
        if (other.size > Integer.MAX_VALUE - size) {
            throw new OutOfMemoryError("Required string length is too large");
        }
        int newSize = size + other.size;
        int length = buffer.length;
        if (counter == 1 && newSize <= length) {
            if (other == this) {
                // 先将原串复制到后半段，再利用重叠复制插入，后缀仍在最终位置。
                System.arraycopy(buffer, 0, buffer, size, size);
                System.arraycopy(buffer, size, buffer, index, size);
            } else {
                System.arraycopy(buffer, index, buffer, index + other.size, size - index);
                System.arraycopy(other.buffer, 0, buffer, index, other.size);
            }
            size = newSize;
            return this;
        }
        int newLength = length;
        if (newSize > length) {
            int preferredLength = MathUtils.increaseByHalf(length);
            if (preferredLength < 0) {
                preferredLength = Integer.MAX_VALUE;
            }
            newLength = MathUtils.max(newSize, preferredLength, 16);
        }
        byte[] newBuffer = new byte[newLength];
        System.arraycopy(buffer, 0, newBuffer, 0, index);
        System.arraycopy(other.buffer, 0, newBuffer, index, other.size);
        System.arraycopy(buffer, index, newBuffer, index + other.size, size - index);

        PhpStringBuffer result = counter == 1 ? this : new PhpStringBuffer();
        result.buffer = newBuffer;
        result.size = newSize;
        return result;
    }

    /**
     * 修改指定下标的字节，字符串长度保持不变。
     * @param index 要修改的位置，范围为 [0, size)
     * @param v 新值
     * @return 当仅有一处引用当前对象时，会进行原地修改并返回自身，否则返回一个新对象。
     */
    PhpStringBuffer set(int index, byte v) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index: " + index + ", size: " + size);
        }
        PhpStringBuffer result = copyIfShared();
        result.buffer[index] = v;
        return result;
    }

    /**
     * 从指定下标开始覆盖连续多个字节，字符串长度保持不变。
     * @param index 覆盖的起始位置
     * @param values 要写入的全部字节，必须能放入现有字符串范围内
     * @return 当仅有一处引用当前对象时，会进行原地修改并返回自身，否则返回一个新对象。
     */
    PhpStringBuffer set(int index, byte[] values) {
        return set(index, values, 0, values.length);
    }

    /**
     * 使用数组中的指定片段覆盖连续多个字节，字符串长度保持不变。
     * @param index 覆盖的起始位置；length 为 0 时允许等于 size
     * @param values 源字节数组，允许与当前底层数组相同
     * @param offset 源数组中片段的起始位置
     * @param length 要写入的字节数，目标范围必须位于现有字符串内
     * @return 当仅有一处引用当前对象时，会进行原地修改并返回自身，否则返回一个新对象。
     */
    PhpStringBuffer set(int index, byte[] values, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, values.length);
        Objects.checkFromIndexSize(index, length, size);
        PhpStringBuffer result = copyIfShared();
        System.arraycopy(values, offset, result.buffer, index, length);
        return result;
    }

    /**
     * 用指定字节序列替换 [from, to) 区间，允许插入、删除和变长替换。
     * @return 独占时更新并返回自身，共享时返回一个新对象
     */
    PhpStringBuffer replaceRange(int from, int to, PhpStringBuffer replacement) {
        Objects.requireNonNull(replacement, "replacement");
        Objects.checkFromToIndex(from, to, size);
        int newSize = replacementSize(size, 1, to - from, replacement.size);
        byte[] newBuffer = new byte[newSize];
        System.arraycopy(buffer, 0, newBuffer, 0, from);
        System.arraycopy(replacement.buffer, 0, newBuffer, from, replacement.size);
        System.arraycopy(buffer, to, newBuffer, from + replacement.size, size - to);
        return applyReplacement(newBuffer, newSize);
    }

    /**
     * 从左到右替换模式的所有不重叠匹配，替换内容不参与本轮搜索。
     * <p>翻译自 PHP 7.2 的 php_char_to_str_ex、php_str_to_str_ex 和 str_replace
     * 的空模式分支（php-7.2.34，ext/standard/string.c）。</p>
     * @return 未命中或模式为空时返回自身；发生替换时，独占则更新自身，共享则返回新对象
     */
    PhpStringBuffer replaceAll(PhpStringBuffer needle, PhpStringBuffer replacement) {
        return replaceAllWithCount(needle, replacement).buffer();
    }

    /**
     * 与 replaceAll 相同，同时返回替换次数，供 PHP str_replace 的 count 参数使用。
     * <p>翻译自 PHP 7.2 的 php_char_to_str_ex、php_str_to_str_ex，
     * 保留单字节、等长、变长和整串匹配分支；搜索表在同一次操作中复用。</p>
     */
    ReplaceResult replaceAllWithCount(PhpStringBuffer needle, PhpStringBuffer replacement) {
        Objects.requireNonNull(needle, "needle");
        Objects.requireNonNull(replacement, "replacement");
        int needleSize = needle.size;
        if (needleSize == 0 || needleSize > size) {
            return new ReplaceResult(this, 0);
        }
        if (needleSize == 1) {
            return replaceByteWithCount(needle.buffer[0], replacement);
        }
        if (needleSize == size) {
            if (!Arrays.equals(buffer, 0, size, needle.buffer, 0, needleSize)) {
                return new ReplaceResult(this, 0);
            }
            byte[] newBuffer = Arrays.copyOf(replacement.buffer, replacement.size);
            return new ReplaceResult(applyReplacement(newBuffer, replacement.size), 1);
        }

        PhpStringSearch search = new PhpStringSearch(needle.buffer, needleSize);
        if (needleSize == replacement.size) {
            byte[] newBuffer = null;
            int count = 0;
            int from = 0;
            int match;
            while ((match = search.indexOf(buffer, from, size)) >= 0) {
                // 按 PHP 的实现，仅在首次命中时分配；保留原数组直到搜索结束，
                // 使模式、替换内容与自身别名时仍然按原内容搜索和复制。
                if (newBuffer == null) {
                    newBuffer = Arrays.copyOf(buffer, size);
                }
                System.arraycopy(replacement.buffer, 0, newBuffer, match, needleSize);
                ++count;
                from = match + needleSize;
            }
            if (newBuffer == null) {
                return new ReplaceResult(this, 0);
            }
            return new ReplaceResult(applyReplacement(newBuffer, size), count);
        }

        int count = 0;
        int from = 0;
        int match;
        while ((match = search.indexOf(buffer, from, size)) >= 0) {
            ++count;
            from = match + needleSize;
        }
        if (count == 0) {
            return new ReplaceResult(this, 0);
        }

        int newSize = replacementSize(size, count, needleSize, replacement.size);
        byte[] newBuffer = new byte[newSize];
        int read = 0;
        int write = 0;
        while ((match = search.indexOf(buffer, read, size)) >= 0) {
            int unchanged = match - read;
            System.arraycopy(buffer, read, newBuffer, write, unchanged);
            write += unchanged;
            System.arraycopy(replacement.buffer, 0, newBuffer, write, replacement.size);
            write += replacement.size;
            read = match + needleSize;
        }
        System.arraycopy(buffer, read, newBuffer, write, size - read);
        return new ReplaceResult(applyReplacement(newBuffer, newSize), count);
    }

    /** 翻译自 PHP 7.2 的 php_char_to_str_ex，保留大小写敏感的单字节分支。 */
    private ReplaceResult replaceByteWithCount(byte value, PhpStringBuffer replacement) {
        int count = 0;
        for (int i = 0; i < size; ++i) {
            if (buffer[i] == value) {
                ++count;
            }
        }
        if (count == 0) {
            return new ReplaceResult(this, 0);
        }

        int newSize = replacementSize(size, count, 1, replacement.size);
        byte[] newBuffer = new byte[newSize];
        int read = 0;
        int write = 0;
        for (int match = 0; match < size; ++match) {
            if (buffer[match] == value) {
                int unchanged = match - read;
                System.arraycopy(buffer, read, newBuffer, write, unchanged);
                write += unchanged;
                System.arraycopy(replacement.buffer, 0, newBuffer, write, replacement.size);
                write += replacement.size;
                read = match + 1;
            }
        }
        System.arraycopy(buffer, read, newBuffer, write, size - read);
        return new ReplaceResult(applyReplacement(newBuffer, newSize), count);
    }

    /** 对应 PHP 的 zend_string_safe_alloc，先使用 long 计算长度再检查 Java 数组限制。 */
    private static int replacementSize(int size, int count, int needleSize, int replacementSize) {
        long result = size + (long) count * (replacementSize - needleSize);
        if (result < 0 || result > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Required string length is too large");
        }
        return (int) result;
    }

    private PhpStringBuffer applyReplacement(byte[] newBuffer, int newSize) {
        PhpStringBuffer result = counter == 1 ? this : new PhpStringBuffer();
        result.buffer = newBuffer;
        result.size = newSize;
        return result;
    }

    /** 替换后的缓冲区和替换次数。 */
    record ReplaceResult(PhpStringBuffer buffer, int count) { }

    private PhpStringBuffer copyIfShared() {
        if (counter == 1) {
            return this;
        }
        PhpStringBuffer result = new PhpStringBuffer();
        result.buffer = buffer.clone();
        result.size = size;
        return result;
    }

    /**
     * 登记一个新的共享引用，后续修改会进行写时复制。
     * @return 当前对象
     */
    PhpStringBuffer share() {
        // 使用饱和计数，避免溢出后将共享对象误判为独占。
        if (counter < Integer.MAX_VALUE) {
            ++counter;
        }
        return this;
    }

}