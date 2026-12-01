/*
 * Decimal conversion adapted from PHP 7.2.34, Zend/zend_strtod.c (strtod/bigcomp).
 * https://github.com/php/php-src/blob/php-7.2.34/Zend/zend_strtod.c
 *
 * The author of this software is David M. Gay.
 * Copyright (c) 1991, 2000, 2001 by Lucent Technologies.
 *
 * Permission to use, copy, modify, and distribute this software for any
 * purpose without fee is hereby granted, provided that this entire notice
 * is included in all copies of any software which is or includes a copy
 * or modification of this software and in all copies of the supporting
 * documentation for such software.
 *
 * THIS SOFTWARE IS BEING PROVIDED "AS IS", WITHOUT ANY EXPRESS OR IMPLIED
 * WARRANTY.  IN PARTICULAR, NEITHER THE AUTHOR NOR LUCENT MAKES ANY
 * REPRESENTATION OR WARRANTY OF ANY KIND CONCERNING THE MERCHANTABILITY
 * OF THIS SOFTWARE OR ITS FITNESS FOR ANY PARTICULAR PURPOSE.
 */
package top.kmar.p2j.abi.values.string;

import java.math.BigInteger;

/**
 * binary64、最近偶数舍入下的 PHP 十进制慢路径。
 *
 * <p>Java 适配：用 BigInteger 的精确商和余数代替 C 的候选值修正循环；
 * 保留 strtod/bigcomp 的完整输入比较、精确中点判定和 round-even 规则。
 * 所有有效数字都参与比较，不用截断后的前缀决定长输入的舍入方向。
 * 指数截断和数字边界由扫描器按 PHP 规则提供。
 */
final class PhpStringDecimal {

    private static final BigInteger FIVE = BigInteger.valueOf(5);
    private static final BigInteger BILLION = BigInteger.valueOf(1_000_000_000);
    private static final long FRACTION_MASK = (1L << 52) - 1;

    private PhpStringDecimal() { }

    /** 返回绝对值；符号（包括负零）由调用方统一应用。 */
    static double toDouble(PhpStringBuffer bytes, PhpStringNumeric.Parsed parsed) {
        int first = parsed.start();
        while (first < parsed.mantissaEnd()
                && (bytes.get(first) == '+' || bytes.get(first) == '-'
                || bytes.get(first) == '0' || bytes.get(first) == '.')) {
            ++first;
        }
        if (first == parsed.mantissaEnd()) {
            return 0.0;
        }

        int last = parsed.mantissaEnd();
        int trailingZeros = 0;
        while (last > first && (bytes.get(last - 1) == '0' || bytes.get(last - 1) == '.')) {
            if (bytes.get(--last) == '0') {
                ++trailingZeros;
            }
        }
        int digits = last - first;
        for (int i = first; i < last; ++i) {
            if (bytes.get(i) == '.') {
                --digits;
                break;
            }
        }
        long exponent = parsed.exponent10() + trailingZeros;
        long decimalOrder = digits + exponent;
        // 先排除确定溢出/归零的输入，避免为巨大指数构造十次幂。
        if (decimalOrder > 309) {
            return Double.POSITIVE_INFINITY;
        }
        if (decimalOrder < -323) {
            return 0.0;
        }

        BigInteger coefficient = readCoefficient(bytes, first, last);
        BigInteger numerator;
        BigInteger denominator;
        if (exponent >= 0) {
            int power = Math.toIntExact(exponent);
            numerator = coefficient.multiply(FIVE.pow(power)).shiftLeft(power);
            denominator = BigInteger.ONE;
        } else {
            int power = Math.toIntExact(-exponent);
            numerator = coefficient;
            denominator = FIVE.pow(power).shiftLeft(power);
        }
        return roundToDouble(numerator, denominator);
    }

    private static BigInteger readCoefficient(PhpStringBuffer bytes, int first, int last) {
        BigInteger value = BigInteger.ZERO;
        int chunk = 0;
        int count = 0;
        for (int i = first; i < last; ++i) {
            byte digit = bytes.get(i);
            if (digit == '.') {
                continue;
            }
            chunk = chunk * 10 + digit - '0';
            if (++count == 9) {
                value = value.multiply(BILLION).add(BigInteger.valueOf(chunk));
                chunk = count = 0;
            }
        }
        if (count != 0) {
            value = value.multiply(BigInteger.TEN.pow(count)).add(BigInteger.valueOf(chunk));
        }
        return value;
    }

    private static double roundToDouble(BigInteger numerator, BigInteger denominator) {
        int exponent = numerator.bitLength() - denominator.bitLength();
        int comparison = exponent >= 0
                ? numerator.compareTo(denominator.shiftLeft(exponent))
                : numerator.shiftLeft(-exponent).compareTo(denominator);
        if (comparison < 0) {
            --exponent;
        }
        if (exponent > 1023) {
            return Double.POSITIVE_INFINITY;
        }

        // 正规数取 53 位；次正规数使用固定的 2^-1074 间隔。
        int unitExponent = Math.max(exponent - 52, -1074);
        BigInteger scaledNumerator = unitExponent < 0 ? numerator.shiftLeft(-unitExponent) : numerator;
        BigInteger scaledDenominator = unitExponent > 0 ? denominator.shiftLeft(unitExponent) : denominator;
        BigInteger[] division = scaledNumerator.divideAndRemainder(scaledDenominator);
        long significand = division[0].longValueExact();
        int halfway = division[1].shiftLeft(1).compareTo(scaledDenominator);
        if (halfway > 0 || (halfway == 0 && (significand & 1) != 0)) {
            ++significand;
        }
        if (exponent < -1022) {
            // 舍入成最小正规数时，significand == 2^52，位模式同样适用。
            return Double.longBitsToDouble(significand);
        }
        if (significand == (1L << 53)) {
            significand >>>= 1;
            if (++exponent > 1023) {
                return Double.POSITIVE_INFINITY;
            }
        }
        return Double.longBitsToDouble(((long) (exponent + 1023) << 52) | (significand & FRACTION_MASK));
    }
}
