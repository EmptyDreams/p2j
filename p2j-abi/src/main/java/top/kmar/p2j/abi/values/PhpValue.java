package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/**
 * 可变的 PHP 变量值单元，数据与类型行为由 {@link IPhpData} 实现。
 *
 * <p>普通赋值使用 {@code lhs.assign(rhs)}，每个槽登记自己持有的 {@link IRefCounted} 值。
 * 引用赋值让多个变量共享同一个 PhpValue 实例。
 * 数组的写入和写时复制通过专门的修改路径处理，不使用 set 完成元素修改。
 */
public final class PhpValue {

    private IPhpData value = PhpNull.INSTANCE;

    public PhpValue() {
    }

    /** 接收数据并为本槽登记持有。 */
    public PhpValue(IPhpData value) {
        set(value);
    }

    /** 借用当前值。需要独立保存时可赋给其他槽，或用 copy 获取副本。 */
    public IPhpData get() {
        return value;
    }

    /** 接收求值结果。写回自身、整串替换和未命中都按结果身份结算。 */
    public void set(IPhpData value) {
        Objects.requireNonNull(value, "value");
        if (this.value == value) return;
        if (value instanceof IRefCounted incoming) incoming.share();
        if (this.value instanceof IRefCounted outgoing) outgoing.release();
        this.value = value;
    }

    /** 从另一个 PHP 槽按值赋值，支持写时复制的值由两个槽共享。 */
    public void assign(PhpValue source) {
        if (this == source) return;
        IPhpData incoming = source.value;
        set(incoming instanceof IRefCounted ? incoming : incoming.copy());
    }

    public void unset() {
        set(PhpNull.INSTANCE);
    }

    public boolean toBoolean() {
        return value.toBoolean();
    }

    public long toLong() {
        return value.toLong();
    }

    public double toDouble() {
        return value.toDouble();
    }

    public PhpString toPhpString() {
        return value.toPhpString();
    }

    /** PHP 8.5 的 {@code <=>}，不保证满足 Java 排序比较器的契约。 */
    public int compare(PhpValue other) {
        Objects.requireNonNull(other, "other");
        return value.compare(other.value);
    }

    /** Java 可读表示；PHP 字符串转换使用 toPhpString。 */
    @Override
    public String toString() {
        return "PhpValue[" + value + "]";
    }

}
