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

import top.kmar.p2j.abi.exceptions.P2jInternalException;

import java.util.Objects;

/** 管理字符串的共享引用和写时复制。 */
final class PhpStringBuffer {

    static final PhpStringBuffer EMPTY_BUFFER = new PhpStringBuffer().share();

    private final ByteArrayList bytes;

    /** 只有计数为 1 时可原地写入。0 表示已释放，允许溢出为负数，但递增不能回绕到 0。 */
    private int counter = 1;

    PhpStringBuffer() {
        this(new ByteArrayList());
    }

    PhpStringBuffer(byte[] bytes) {
        this(bytes, bytes.length);
    }

    PhpStringBuffer(byte[] bytes, int size) {
        this(new ByteArrayList(bytes, size));
    }

    private PhpStringBuffer(ByteArrayList bytes) {
        this.bytes = bytes;
    }

    int size() {
        return bytes.size();
    }

    boolean isEmpty() {
        return bytes.isEmpty();
    }

    int compareBytes(PhpStringBuffer other) {
        return bytes.compareBytes(other.bytes);
    }

    byte get(int index) {
        return bytes.get(index);
    }

    int indexOf(PhpStringBuffer needle) {
        return indexOf(needle, 0);
    }

    int indexOf(PhpStringBuffer needle, int fromIndex) {
        return bytes.indexOf(needle.bytes, fromIndex);
    }

    int lastIndexOf(PhpStringBuffer needle) {
        return lastIndexOf(needle, size());
    }

    int lastIndexOf(PhpStringBuffer needle, int fromIndex) {
        return bytes.lastIndexOf(needle.bytes, fromIndex);
    }

    PhpStringBuffer insert(PhpStringBuffer other, int index) {
        PhpStringBuffer result = writeTarget();
        result.bytes.insertFrom(bytes, index, other.bytes);
        return result;
    }

    PhpStringBuffer set(int index, byte value) {
        PhpStringBuffer result = writeTarget();
        result.bytes.setFrom(bytes, index, value);
        return result;
    }

    PhpStringBuffer set(int index, byte[] values) {
        return set(index, values, 0, values.length);
    }

    PhpStringBuffer set(int index, byte[] values, int offset, int length) {
        PhpStringBuffer result = writeTarget();
        result.bytes.setFrom(bytes, index, values, offset, length);
        return result;
    }

    PhpStringBuffer replaceRange(int from, int to, PhpStringBuffer replacement) {
        PhpStringBuffer result = writeTarget();
        result.bytes.replaceRangeFrom(bytes, from, to, replacement.bytes);
        return result;
    }

    /** 返回结果自带一份引用，调用方用完后需释放。 */
    PhpStringBuffer replaceAll(PhpStringBuffer needle, PhpStringBuffer replacement) {
        return replaceAllWithCount(needle, replacement).buffer();
    }

    /** 与 replaceAll 相同，同时返回 PHP str_replace 的替换次数。 */
    ReplaceResult replaceAllWithCount(PhpStringBuffer needle, PhpStringBuffer replacement) {
        Objects.requireNonNull(replacement, "replacement");
        int firstMatch = indexOf(needle);
        if (firstMatch < 0) {
            return new ReplaceResult(share(), 0);
        }
        if (needle.size() == size()) {
            return new ReplaceResult(replacement.share(), 1);
        }

        PhpStringBuffer result = writeTarget();
        int count = result.bytes.replaceAllFrom(bytes, needle.bytes, replacement.bytes, firstMatch);
        return new ReplaceResult(result == this ? share() : result, count);
    }

    record ReplaceResult(PhpStringBuffer buffer, int count) { }

    /** 共享时将原串只用作数据源，由字节操作直接写入新目标。 */
    private PhpStringBuffer writeTarget() {
        return counter == 1 ? this : new PhpStringBuffer();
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