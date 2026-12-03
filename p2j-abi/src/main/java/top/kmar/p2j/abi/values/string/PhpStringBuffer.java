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

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.containers.IntWrapper;
import top.kmar.p2j.abi.exceptions.P2jInternalException;
import top.kmar.p2j.abi.utils.MathUtils;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

class PhpStringBuffer {

    private static final byte[] EMPTY_BYTES = new byte[0];
    static final PhpStringBuffer EMPTY_BUFFER = new PhpStringBuffer().share();

    private int size = 0;
    private byte[] buffer;
    /**
     * <p>引用计数器，记录有多少地方在持有当前对象，用于判断修改字节时是否需要复制。
     * <p>常见的状态有：
     * <ol>
     *     <li><code>=1</code>: 仅有一个字符串持有当前缓存，可以本地修改；
     *     <li><code>=0</code>: 没有任何地方持有当前缓存，该状态可能存在，但正常情况下进入这种状态后对象已经可以被 GC 回收；
     *     <li><code>!=1&!=0</code>: 有不止一个字符串持有当前缓存，不能本地修改。
     * </ol>
     * <p>注意：计数器的值极端情况下可能是负数，溢出回绕时设计之中的行为，但回绕到 0 是不允许的。
     */
    private int counter = 1;

    PhpStringBuffer() {
        buffer = EMPTY_BYTES;
    }

    PhpStringBuffer(byte[] bytes) {
        buffer = bytes;
        size = bytes.length;
    }

    PhpStringBuffer(byte[] bytes, int size) {
        buffer = bytes;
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

    int compareBytes(PhpStringBuffer other) {
        return Integer.signum(Arrays.compareUnsigned(buffer, 0, size, other.buffer, 0, other.size));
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
     * 从指定位置开始正向搜索。
     * @param needle 要搜索的字节序列
     * @param fromIndex 搜索起始位置，范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int indexOf(PhpStringBuffer needle, int fromIndex) {
        Objects.requireNonNull(needle, "needle");
        if (fromIndex < 0 || fromIndex > size) {
            throw new IndexOutOfBoundsException("index: " + fromIndex + ", size: " + size);
        }
        return indexOf(needle, fromIndex, size);
    }

    private int indexOf(PhpStringBuffer needle, int fromIndex, int endIndex) {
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
     * 搜索模式的最后出现位置。
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int lastIndexOf(PhpStringBuffer needle) {
        return lastIndexOf(needle, size);
    }

    /**
     * 从指定位置开始反向搜索。
     * @param needle 要搜索的字节序列
     * @param fromIndex 匹配起始下标的上界（包含），范围为 [0, size]
     * @return 匹配的起始下标；未找到或模式为空时返回 -1
     */
    int lastIndexOf(PhpStringBuffer needle, int fromIndex) {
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

    private boolean matchesAt(PhpStringBuffer needle, int index) {
        return buffer[index] == needle.buffer[0]
                && Arrays.equals(buffer, index, index + needle.size, needle.buffer, 0, needle.size);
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
        return modify(newSize, newBuffer -> {
            if (newBuffer == buffer) {
                System.arraycopy(buffer, to, buffer, from + replacement.size, size - to);
                System.arraycopy(replacement.buffer, 0, buffer, from, replacement.size);
            } else {
                System.arraycopy(buffer, 0, newBuffer, 0, from);
                System.arraycopy(replacement.buffer, 0, newBuffer, from, replacement.size);
                System.arraycopy(buffer, to, newBuffer, from + replacement.size, size - to);
            }
        });
    }

    /**
     * 从左到右替换模式的所有不重叠匹配，替换内容不参与本轮搜索。
     * @return 替换结果，带一个由调用方负责释放的引用。原串和替换内容保持不变。
     */
    PhpStringBuffer replaceAll(PhpStringBuffer needle, PhpStringBuffer replacement) {
        return replaceAllWithCount(needle, replacement).buffer();
    }

    /**
     * 与 replaceAll 相同，同时返回替换次数，供 PHP str_replace 的 count 参数使用。
     */
    ReplaceResult replaceAllWithCount(PhpStringBuffer needle, PhpStringBuffer replacement) {
        Objects.requireNonNull(needle, "needle");
        Objects.requireNonNull(replacement, "replacement");
        int needleSize = needle.size;
        if (needleSize == 0 || needleSize > size) {
            // 不可能替换内容直接快速返回
            return new ReplaceResult(this.share(), 0);
        }
        if (needleSize == size) {
            if (!Arrays.equals(buffer, 0, size, needle.buffer, 0, needleSize)) {
                return new ReplaceResult(this.share(), 0);
            }
            return new ReplaceResult(replacement.share(), 1);
        }

        if (needleSize == replacement.size) {
            var count = new IntWrapper();
            PhpStringBuffer result = modifyDelay(getter -> {
                int match = indexOf(needle);
                if (match < 0) {
                    return null;
                }
                byte[] newBuffer = getter.get(size, true);
                int matches = 0;
                do {
                    System.arraycopy(replacement.buffer, 0, newBuffer, match, needleSize);
                    ++matches;
                    match = indexOf(needle, match + needleSize);
                } while (match >= 0);
                count.set(matches);
                return newBuffer;
            });
            return new ReplaceResult(result == this ? this.share() : result, count.value());
        }

        int firstMatch = indexOf(needle);
        if (firstMatch < 0) {
            return new ReplaceResult(this.share(), 0);
        }
        int count = 0;
        for (int match = firstMatch; match >= 0; match = indexOf(needle, match + needleSize)) {
            ++count;
        }

        int newSize = replacementSize(size, count, needleSize, replacement.size);
        PhpStringBuffer result = modify(newSize, newBuffer -> {
            int read = 0;
            if (newBuffer == buffer && newSize > size) {
                // 替换的串比原串长时，直接原地替换可能会错误覆盖未访问的内容，所以先将数据移动到右侧
                read = newSize - size;
                System.arraycopy(buffer, 0, buffer, read, size);
            }
            int end = read + size;
            int write = 0;
            for (int match = firstMatch + read; match >= 0; match = indexOf(needle, read, end)) {
                int unchanged = match - read;
                System.arraycopy(buffer, read, newBuffer, write, unchanged);
                write += unchanged;
                System.arraycopy(replacement.buffer, 0, newBuffer, write, replacement.size);
                write += replacement.size;
                read = match + needleSize;
            }
            System.arraycopy(buffer, read, newBuffer, write, end - read);
        });
        return new ReplaceResult(result == this ? this.share() : result, count);
    }

    private static int replacementSize(int size, int count, int needleSize, int replacementSize) {
        long result = size + (long) count * (replacementSize - needleSize);
        if (result < 0 || result > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Required string length is too large");
        }
        return (int) result;
    }

    /**
     * 修改 buffer，满足以下条件时将会复用已有的 byte 数组：
     *
     * <ol>
     *     <li> buffer 没有被共享；
     *     <li> 新数组的长度小于等于当前 buffer 的长度；
     *     <li> 新数组的长度大于内存回收的阈值（为了避免空闲位过多浪费内存，在新数组长度过小时会放弃旧数组）
     * </ol>
     *
     * @param newSize 新字符串的有效长度
     * @param consumer 修改 byte 数组的消费者（传入的数组可能有内容也可能没有内容）
     */
    private PhpStringBuffer modify(int newSize, Consumer<byte[]> consumer) {
        if (counter != 1) {
            byte[] newBytes = new byte[newSize];
            consumer.accept(newBytes);
            return new PhpStringBuffer(newBytes, newSize);
        }
        int length = buffer.length;
        if (newSize > length || (newSize < length / 2 && length - newSize > 4096)) {
            byte[] newBytes = new byte[newSize];
            consumer.accept(newBytes);
            buffer = newBytes;
        } else {
            consumer.accept(buffer);
        }
        size = newSize;
        return this;
    }

    /**
     * <p>与 {@link #modify(int, Consumer)} 逻辑类似，但有所区别：
     * <p>该方法会在 callback 中调用 {@link IDelayGetter#get(int, boolean)} 时再创建数组，且允许放弃操作
     * <p>注意：
     * <ul>
     *     <li>返回 null 时请确保<b>没有调用</b> {@link IDelayGetter#get(int, boolean)}
     *     <li>成功时调用一次 {@link IDelayGetter#get(int, boolean)}，并返回取得的数组
     * </ul>
     *
     * @param callback 回调，返回 null 表示放弃修改。
     */
    private PhpStringBuffer modifyDelay(Function<IDelayGetter, byte @Nullable []> callback) {
        if (counter != 1) {
            byte[] newBytes = callback.apply(
                (newSize, copy) -> copy ? Arrays.copyOf(buffer, newSize) : new byte[newSize]
            );
            if (newBytes == null) {
                return this;
            }
            return new PhpStringBuffer(newBytes);
        }
        var newSizeWrapper = new IntWrapper();
        byte[] newBytes = callback.apply(
            (newSize, copy) -> {
                int length = buffer.length;
                newSizeWrapper.set(newSize);
                if (newSize > length || (newSize < length / 2 && length - newSize > 4096)) {
                    return copy ? Arrays.copyOf(buffer, newSize) : new byte[newSize];
                } else {
                    return buffer;
                }
            }
        );
        if (newBytes != null) {
            buffer = newBytes;
            size = newSizeWrapper.value();
        }
        return this;
    }

    public interface IDelayGetter {

        byte[] get(int newSize, boolean copy);

    }

    /** 替换后的缓冲区和替换次数。 */
    record ReplaceResult(PhpStringBuffer buffer, int count) { }

    private PhpStringBuffer copyIfShared() {
        if (counter == 1) {
            return this;
        }
        return new PhpStringBuffer(buffer.clone(), size);
    }

    /**
     * 登记一个新的共享引用
     */
    PhpStringBuffer share() {
        if (++counter == 0) {
            throw new P2jInternalException("counter overflow: wrapped to 0 after increment");
        }
        return this;
    }

    /**
     * 释放一个共享引用
     */
    PhpStringBuffer release() {
        if (counter-- == 0) {
            throw new P2jInternalException("counter underflow: release called when counter is 0");
        }
        return this;
    }

}