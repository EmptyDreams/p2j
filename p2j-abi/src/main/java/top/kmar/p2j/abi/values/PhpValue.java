package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/**
 * 可变的 PHP 变量值单元，数据与类型行为由 {@link IPhpData} 实现。
 *
 * <p>普通赋值使用 {@code lhs.set(rhs.get().copy())}，set 只替换引用。
 * 引用赋值让多个变量共享同一个 PhpValue 实例。
 * 数组的写入和写时复制通过专门的修改路径处理，不使用 set 完成元素修改。
 */
public final class PhpValue {

    private IPhpData value;

    public PhpValue() {
        this(PhpNull.INSTANCE);
    }

    /** 直接保存数据引用，不隐式执行 copy。 */
    public PhpValue(IPhpData value) {
        this.value = Objects.requireNonNull(value, "value");
    }

    public IPhpData get() {
        return value;
    }

    /** 对应 PHP 的赋值操作，只替换引用；调用方按需要先执行 copy。 */
    public void set(IPhpData value) {
        this.value = Objects.requireNonNull(value, "value");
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
