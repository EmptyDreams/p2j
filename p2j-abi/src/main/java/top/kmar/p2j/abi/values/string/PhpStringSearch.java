/*
 * 翻译自 PHP 7.2，固定版本 php-7.2.34：
 * Zend/zend_operators.h: zend_memnstr, zend_memnrstr, zend_memrchr
 * Zend/zend_operators.c: zend_memnstr_ex_pre, zend_memnstr_ex, zend_memnrstr_ex
 * https://github.com/php/php-src/tree/php-7.2.34/Zend
 *
 * Copyright (c) 1998-2018 Zend Technologies Ltd. (http://www.zend.com)
 * Authors: Andi Gutmans, Zeev Suraski, Dmitry Stogov.
 * Translated portions are subject to the Zend Engine License, version 2.00.
 * See src/main/resources/META-INF/php-7.2/LICENSE.ZEND and NOTICE.
 */
package top.kmar.p2j.abi.values.string;

import java.util.Arrays;

/**
 * PHP 7.2 的二进制字符串搜索算法。调用方保证数组范围有效，空模式返回 -1。
 * 每次操作持有一份搜索器，复用正向或反向 Sunday 跳跃表；操作期间模式数组保持不变。
 */
final class PhpStringSearch {

    private final byte[] needle;
    private final int length;
    private int[] forwardShift;
    private int[] reverseShift;

    PhpStringSearch(byte[] needle, int length) {
        this.needle = needle;
        this.length = length;
    }

    /** 翻译自 PHP 7.2 的 zend_memnstr，在 [from, end) 中正向搜索。 */
    int indexOf(byte[] haystack, int from, int end) {
        int available = end - from;
        if (length == 0 || length > available) {
            return -1;
        }
        if (length == 1) {
            for (int position = from; position < end; ++position) {
                if (haystack[position] == needle[0]) {
                    return position;
                }
            }
            return -1;
        }
        if (available < 1024 || length < 9) {
            int last = end - length;
            byte firstByte = needle[0];
            byte lastByte = needle[length - 1];
            for (int position = from; position <= last; ++position) {
                if (haystack[position] == firstByte
                        && haystack[position + length - 1] == lastByte
                        && Arrays.equals(needle, 0, length - 1,
                                haystack, position, position + length - 1)) {
                    return position;
                }
            }
            return -1;
        }
        return indexOfSunday(haystack, from, end);
    }

    /** 翻译自 PHP 7.2 的 zend_memnrstr，在 [from, end) 中反向搜索。 */
    int lastIndexOf(byte[] haystack, int from, int end) {
        int available = end - from;
        if (length == 0 || length > available) {
            return -1;
        }
        if (length == 1) {
            for (int position = end - 1; position >= from; --position) {
                if (haystack[position] == needle[0]) {
                    return position;
                }
            }
            return -1;
        }
        if (available < 1024 || length < 3) {
            byte firstByte = needle[0];
            byte lastByte = needle[length - 1];
            for (int position = end - length; position >= from; --position) {
                if (haystack[position] == firstByte
                        && haystack[position + length - 1] == lastByte
                        && Arrays.equals(needle, 0, length - 1,
                                haystack, position, position + length - 1)) {
                    return position;
                }
            }
            return -1;
        }
        return lastIndexOfSunday(haystack, from, end);
    }

    /** 翻译自 PHP 7.2 的 zend_memnstr_ex，使用 Sunday 算法。 */
    private int indexOfSunday(byte[] haystack, int from, int end) {
        if (forwardShift == null) {
            forwardShift = prepareShift(false);
        }
        int last = end - length;
        int position = from;
        while (position <= last) {
            int matched = 0;
            while (matched < length && needle[matched] == haystack[position + matched]) {
                ++matched;
            }
            if (matched == length) {
                return position;
            }
            if (position == last) {
                return -1;
            }
            int step = forwardShift[haystack[position + length] & 0xff];
            // PHP 可以将指针移到区间外；Java 先检查余量，避免下标加法溢出。
            if (step > last - position) {
                return -1;
            }
            position += step;
        }
        return -1;
    }

    /** 翻译自 PHP 7.2 的 zend_memnrstr_ex，使用反向 Sunday 算法。 */
    private int lastIndexOfSunday(byte[] haystack, int from, int end) {
        if (reverseShift == null) {
            reverseShift = prepareShift(true);
        }
        int position = end - length;
        while (position >= from) {
            int matched = 0;
            while (matched < length && needle[matched] == haystack[position + matched]) {
                ++matched;
            }
            if (matched == length) {
                return position;
            }
            if (position == from) {
                return -1;
            }
            int step = reverseShift[haystack[position - 1] & 0xff];
            if (step > position - from) {
                return -1;
            }
            position -= step;
        }
        return -1;
    }

    /** 翻译自 PHP 7.2 的 zend_memnstr_ex_pre。 */
    private int[] prepareShift(boolean reverse) {
        int[] shift = new int[256];
        Arrays.fill(shift, (int) Math.min(Integer.MAX_VALUE, (long) length + 1));
        if (reverse) {
            for (int i = length - 1; i >= 0; --i) {
                shift[needle[i] & 0xff] = i + 1;
            }
        } else {
            for (int i = 0; i < length; ++i) {
                shift[needle[i] & 0xff] = length - i;
            }
        }
        return shift;
    }

}
