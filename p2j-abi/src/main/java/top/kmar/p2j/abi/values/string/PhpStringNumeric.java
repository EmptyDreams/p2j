/*
 * Adapted from PHP 7.2.34, Zend/zend_operators.c: _is_numeric_string_ex,
 * zendi_smart_strcmp, and Zend/zend_operators.h: zend_dval_to_lval_cap.
 * https://github.com/php/php-src/tree/php-7.2.34/Zend
 * Copyright (c) 1998-2018 Zend Technologies Ltd.
 * Authors: Andi Gutmans, Zeev Suraski, Dmitry Stogov.
 * Translated portions are subject to the Zend Engine License, version 2.00.
 * See src/main/resources/META-INF/php-7.2/LICENSE.ZEND and NOTICE.
 */
package top.kmar.p2j.abi.values.string;

/** PHP 7.2 x64 的静默数字前缀扫描；扫描本身不执行浮点转换。 */
final class PhpStringNumeric {

    enum Kind { NONE, LONG, DOUBLE }
    enum DoublePath { ZERO, INTEGER, FAST, SLOW }

    // 这些十次幂都能由 binary64 精确表示，不能替换为 Math.pow。
    private static final double[] POWERS_OF_TEN = {
            1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10,
            1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18, 1e19,
            1e20, 1e21, 1e22
    };
    private static final String LONG_MIN_DIGITS = "9223372036854775808";
    private static final Parsed NONE = new Parsed(Kind.NONE, 0, 0, 0, false,
            0, 0, 0, 0, 0, 0, false, false);

    private PhpStringNumeric() { }

    /**
     * 保留 Zend 的类型和 oflow_info 语义，数值计算按需进行。
     * mantissa 保存前 15 位，significantDigits 在 16 饱和；全零单独处理。
     */
    record Parsed(Kind kind, int start, int end, int mantissaEnd, boolean negative,
                  long longValue, int overflow, long mantissa, int significantDigits,
                  int fractionDigits, int explicitExponent, boolean exponentClamped,
                  boolean integerFits) {

        long exponent10() {
            return (long) explicitExponent - fractionDigits;
        }

        DoublePath doublePath() {
            if (kind == Kind.NONE || significantDigits == 0) {
                return DoublePath.ZERO;
            }
            if (integerFits) {
                return DoublePath.INTEGER;
            }
            long exponent = exponent10();
            return significantDigits <= 15 && !exponentClamped && exponent >= -22 && exponent <= 22
                    ? DoublePath.FAST : DoublePath.SLOW;
        }

        double toDouble(PhpStringBuffer bytes) {
            DoublePath path = doublePath();
            double value = switch (path) {
                case ZERO -> 0.0;
                case INTEGER -> (double) longValue;
                case FAST -> {
                    int exponent = (int) exponent10();
                    yield exponent >= 0 ? mantissa * POWERS_OF_TEN[exponent]
                            : mantissa / POWERS_OF_TEN[-exponent];
                }
                case SLOW -> PhpStringDecimal.toDouble(bytes, this);
            };
            // INTEGER 已经带符号；无数字前缀必须返回正零。
            return negative && kind != Kind.NONE && path != DoublePath.INTEGER ? -value : value;
        }
    }

    static Parsed scan(PhpStringBuffer bytes) {
        int size = bytes.size();
        int position = 0;
        while (position < size && isSpace(bytes.get(position))) {
            ++position;
        }
        int start = position;
        boolean negative = position < size && bytes.get(position) == '-';
        if (position < size && (negative || bytes.get(position) == '+')) {
            ++position;
        }

        int integerStart = position;
        int integerDigits = 0;
        int significantDigits = 0;
        long magnitude = 0;
        long mantissa = 0;
        while (position < size && isDigit(bytes.get(position))) {
            int digit = bytes.get(position++) - '0';
            if (integerDigits != 0 || digit != 0) {
                ++integerDigits;
            }
            magnitude = magnitude * 10 + digit; // 有意保留 Zend 的二补码累积行为。
            if (significantDigits != 0 || digit != 0) {
                if (significantDigits < 15) {
                    mantissa = mantissa * 10 + digit;
                }
                significantDigits = Math.min(16, significantDigits + 1);
            }
        }
        int integerEnd = position;
        boolean floating = false;
        int fractionDigits = 0;
        if (position < size && bytes.get(position) == '.') {
            floating = true;
            ++position;
            while (position < size && isDigit(bytes.get(position))) {
                int digit = bytes.get(position++) - '0';
                ++fractionDigits;
                if (significantDigits != 0 || digit != 0) {
                    if (significantDigits < 15) {
                        mantissa = mantissa * 10 + digit;
                    }
                    significantDigits = Math.min(16, significantDigits + 1);
                }
            }
        }
        if (integerEnd == integerStart && fractionDigits == 0) {
            return NONE;
        }

        int mantissaEnd = position;
        int exponent = 0;
        boolean exponentClamped = false;
        int zendIntegerEnd = integerEnd;
        if (position < size && (bytes.get(position) == 'e' || bytes.get(position) == 'E')) {
            int cursor = position + 1;
            boolean exponentNegative = cursor < size && bytes.get(cursor) == '-';
            if (cursor < size && (exponentNegative || bytes.get(cursor) == '+')) {
                // Zend 在检查指数有效性之前移动 ptr，19 位整数边界检查也会观察到它。
                zendIntegerEnd = cursor;
                ++cursor;
            }
            int exponentStart = cursor;
            while (cursor < size && isDigit(bytes.get(cursor))) {
                int digit = bytes.get(cursor++) - '0';
                if (exponent > 1999 || exponent * 10 + digit > 19999) {
                    exponentClamped = true;
                    exponent = 19999;
                } else {
                    exponent = exponent * 10 + digit;
                }
            }
            if (cursor != exponentStart) {
                floating = true;
                position = cursor;
                if (exponentNegative) {
                    exponent = -exponent;
                }
            }
        }

        long longValue = negative ? -magnitude : magnitude;
        boolean integerFits = !floating && integerDigits <= 19
                && Long.compareUnsigned(magnitude, negative ? Long.MIN_VALUE : Long.MAX_VALUE) <= 0;
        Kind kind = floating ? Kind.DOUBLE : Kind.LONG;
        int overflow = 0;
        // 有数值输出时，Zend 在第 20 位之后先判溢出，再处理后续小数点/指数。
        if (integerDigits >= 20) {
            kind = Kind.DOUBLE;
            overflow = negative ? -1 : 1;
        } else if (!floating && integerDigits == 19) {
            int comparison = compareLongMinDigits(bytes, zendIntegerEnd - integerDigits);
            if (comparison > 0 || (comparison == 0 && !negative)) {
                kind = Kind.DOUBLE;
                overflow = negative ? -1 : 1;
            }
        }
        return new Parsed(kind, start, position, mantissaEnd, negative, longValue, overflow,
                mantissa, significantDigits, fractionDigits, exponent, exponentClamped, integerFits);
    }

    /** 对应 Zend 的 strcmp，包含数字之后的字节和尾部 NUL 哨兵。 */
    private static int compareLongMinDigits(PhpStringBuffer bytes, int position) {
        for (int i = 0; i < LONG_MIN_DIGITS.length(); ++i) {
            int actual = byteOrZero(bytes, position + i);
            int expected = LONG_MIN_DIGITS.charAt(i);
            if (actual != expected) {
                return Integer.compare(actual, expected);
            }
        }
        return Integer.compare(byteOrZero(bytes, position + LONG_MIN_DIGITS.length()), 0);
    }

    private static int byteOrZero(PhpStringBuffer bytes, int position) {
        return position < bytes.size() ? bytes.get(position) & 0xff : 0;
    }

    /** 翻译自 zend_dval_to_lval_cap；不同于 PHP 浮点类型自身的整数转换。 */
    static long toLongCapped(double value) {
        if (!Double.isFinite(value)) {
            return 0;
        }
        return (long) value; // JVM 对有限越界值正好采用饱和转换。
    }

    /** 翻译自 zendi_smart_strcmp，保留运算顺序及 oflow_info 回退。 */
    static int compare(PhpStringBuffer left, PhpStringBuffer right) {
        Parsed a = scan(left);
        Parsed b = scan(right);
        if (a.kind == Kind.NONE || b.kind == Kind.NONE
                || a.end != left.size() || b.end != right.size()) {
            return compareBytes(left, right);
        }
        if (a.kind == Kind.LONG && b.kind == Kind.LONG) {
            return Long.compare(a.longValue, b.longValue);
        }
        double x = a.kind == Kind.DOUBLE ? a.toDouble(left) : 0.0;
        double y = b.kind == Kind.DOUBLE ? b.toDouble(right) : 0.0;
        if (a.overflow != 0 && a.overflow == b.overflow && x - y == 0.0) {
            return compareBytes(left, right);
        }
        if (a.kind != Kind.DOUBLE) {
            if (b.overflow != 0) {
                return -b.overflow;
            }
            x = a.longValue;
        } else if (b.kind != Kind.DOUBLE) {
            if (a.overflow != 0) {
                return a.overflow;
            }
            y = b.longValue;
        } else if (x == y && !Double.isFinite(x)) {
            return compareBytes(left, right);
        }
        double difference = x - y;
        return difference < 0 ? -1 : difference == 0 ? 0 : 1;
    }

    private static int compareBytes(PhpStringBuffer left, PhpStringBuffer right) {
        int common = Math.min(left.size(), right.size());
        for (int i = 0; i < common; ++i) {
            int comparison = Integer.compare(left.get(i) & 0xff, right.get(i) & 0xff);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.size(), right.size());
    }

    private static boolean isDigit(byte value) {
        return value >= '0' && value <= '9';
    }

    private static boolean isSpace(byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r'
                || value == '\u000b' || value == '\f';
    }
}
