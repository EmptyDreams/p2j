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
import top.kmar.p2j.abi.exceptions.P2jInternalException;
import top.kmar.p2j.abi.exceptions.PhpTypeError;
import top.kmar.p2j.abi.values.IPhpData;
import top.kmar.p2j.abi.values.IRefCounted;
import top.kmar.p2j.abi.values.PhpFloat;
import top.kmar.p2j.abi.values.PhpInt;

import java.util.Objects;

/**
 * PHP 字节字符串。持有方登记共享关系，字符串操作返回结果时由接收方登记。
 * 独占的写入目标可以原地修改；需要保留原值时应先为它取得独立持有。
 */
public final class PhpString implements IRefCounted {

    private final ByteArrayList bytes;
    private int owners;

    public PhpString() {
        bytes = new ByteArrayList();
    }

    public PhpString(byte[] bytes) {
        this(bytes.clone(), bytes.length);
    }

    /** 接管存储，只有前 size 个字节属于字符串。 */
    PhpString(byte[] storage, int size) {
        bytes = new ByteArrayList(storage, size);
    }

    @Override
    public PhpString share() {
        owners = Math.incrementExact(owners);
        return this;
    }

    @Override
    public void release() {
        if (owners == 0) throw new P2jInternalException("No string owner to release");
        --owners;
    }

    @Override
    public boolean isExclusive() {
        return owners == 1;
    }

    public int size() {
        return bytes.size();
    }

    public boolean isEmpty() {
        return bytes.isEmpty();
    }

    public byte get(int index) {
        return bytes.get(index);
    }

    public int indexOf(PhpString needle) {
        return indexOf(needle, 0);
    }

    public int indexOf(PhpString needle, int fromIndex) {
        return bytes.indexOf(needle.bytes, fromIndex);
    }

    public int lastIndexOf(PhpString needle) {
        return lastIndexOf(needle, size());
    }

    public int lastIndexOf(PhpString needle, int fromIndex) {
        return bytes.lastIndexOf(needle.bytes, fromIndex);
    }

    public PhpString insert(PhpString other, int index) {
        PhpString result = writeTarget();
        result.bytes.insertFrom(bytes, index, other.bytes);
        return result;
    }

    public PhpString set(int index, byte value) {
        PhpString result = writeTarget();
        result.bytes.setFrom(bytes, index, value);
        return result;
    }

    public PhpString set(int index, byte[] values) {
        return set(index, values, 0, values.length);
    }

    public PhpString set(int index, byte[] values, int offset, int length) {
        PhpString result = writeTarget();
        result.bytes.setFrom(bytes, index, values, offset, length);
        return result;
    }

    public PhpString replaceRange(int from, int to, PhpString replacement) {
        PhpString result = writeTarget();
        result.bytes.replaceRangeFrom(bytes, from, to, replacement.bytes);
        return result;
    }

    /** 未命中时返回原串，整串匹配时返回替换串。接收方负责登记结果的持有。 */
    public PhpString replaceAll(PhpString needle, PhpString replacement) {
        return replaceAllWithCount(needle, replacement).value();
    }

    /** 与 replaceAll 相同，同时返回 PHP str_replace 的替换次数。 */
    public ReplaceResult replaceAllWithCount(PhpString needle, PhpString replacement) {
        Objects.requireNonNull(replacement, "replacement");
        int firstMatch = indexOf(needle);
        if (firstMatch < 0) {
            return new ReplaceResult(this, 0);
        }
        if (needle.size() == size()) {
            return new ReplaceResult(replacement, 1);
        }

        PhpString result = writeTarget();
        int count = result.bytes.replaceAllFrom(bytes, needle.bytes, replacement.bytes, firstMatch);
        return new ReplaceResult(result, count);
    }

    public record ReplaceResult(PhpString value, int count) { }

    /** 共享时将原串只用作数据源，由字节操作直接写入新目标。 */
    private PhpString writeTarget() {
        return isExclusive() ? this : new PhpString();
    }

    @Override
    public boolean toBoolean() {
        var size = bytes.size();
        return switch (size) {
            case 0 -> false;
            case 1 -> bytes.get(0) != '0';
            default -> true;
        };
    }

    /** 检测完整的 PHP 数字字符串，允许尾随 ASCII 空白。 */
    public boolean isNumeric() {
        return PhpStringNumeric.scan(this).isComplete(this);
    }

    /** 算术上下文的数字转换。无数字前缀时抛出 PHP TypeError。 */
    public IPhpData toNumber() {
        var parsed = PhpStringNumeric.scan(this);
        if (parsed.kind() == PhpStringNumeric.Kind.NONE) {
            throw new PhpTypeError("Cannot convert non-numeric string to a number");
        }
        // TODO: 数字前缀之后还有非空白内容时，报告 PHP E_WARNING。
        return numberFrom(parsed);
    }

    /** 完整数字字符串的值，供数字与字符串比较使用。 */
    public @Nullable IPhpData numericValue() {
        var parsed = PhpStringNumeric.scan(this);
        return parsed.isComplete(this) ? numberFrom(parsed) : null;
    }

    /** 静默转换字符串的数字前缀，供资源与字符串的比较使用。 */
    public IPhpData toNumberSilently() {
        return numberFrom(PhpStringNumeric.scan(this));
    }

    private IPhpData numberFrom(PhpStringNumeric.Parsed parsed) {
        return switch (parsed.kind()) {
            case NONE -> new PhpInt(0);
            case LONG -> new PhpInt(parsed.longValue());
            case DOUBLE -> new PhpFloat(parsed.toDouble(this));
        };
    }

    /** PHP 宽松比较，包含完整数字字符串判定和溢出回退规则。 */
    public int compareLoose(PhpString other) {
        Objects.requireNonNull(other, "other");
        return this == other ? 0 : PhpStringNumeric.compare(this, other);
    }

    /** 按无符号字节顺序比较。 */
    public int compareBytes(PhpString other) {
        return bytes.compareBytes(other.bytes);
    }

    @Override
    public long toLong() {
        var parsed = PhpStringNumeric.scan(this);
        return switch (parsed.kind()) {
            case NONE -> 0;
            case LONG -> parsed.longValue();
            case DOUBLE -> PhpStringNumeric.toLongCapped(parsed.toDouble(this));
        };
    }

    @Override
    public double toDouble() {
        return PhpStringNumeric.scan(this).toDouble(this);
    }

    @Override
    public PhpString toPhpString() {
        return this;
    }

    /** 供 Java 调用方独立保存的字节快照。槽间按值赋值通过 PhpValue.assign 共享。 */
    @Override
    public PhpString copy() {
        return new PhpString(bytes.toByteArray(), size());
    }

}
