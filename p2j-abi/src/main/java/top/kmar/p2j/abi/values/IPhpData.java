package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/**
 * PHP 值的数据与类型行为；可变的变量值单元由 {@link PhpValue} 管理。
 *
 * <p>Java 的 equals/hashCode 用于 Java 值语义，不代表 PHP 的相等运算。
 * toString 用于可读表示，PHP 字符串转换使用 {@link #toPhpString()}。
 */
public non-sealed interface IPhpData extends ISlotContent {

    @Override
    default IPhpData read() {
        return this;
    }

    @Override
    default IPhpData write(IPhpData value) {
        return Objects.requireNonNull(value, "value");
    }

    @Override
    default PhpReference asReference() {
        return new PhpReference(this);
    }

    /** 按值赋给其他槽时，写时复制类型可直接交给接收槽登记。 */
    default IPhpData forAssignment() {
        return copy();
    }

    /** PHP 显式布尔转换。 */
    boolean toBoolean();

    /** PHP 显式整数转换；尚未支持的转换必须明确抛出异常。 */
    long toLong();

    /** PHP 显式浮点转换。 */
    double toDouble();

    /** PHP 字符串转换，保留字节表示；具体字符串存储尚未实现。 */
    PhpString toPhpString();

    /**
     * 按 PHP 8.5 的 {@code <=>} 规则比较。
     *
     * <p>不保证满足 Java 排序比较器的契约，也不保证交换操作数后结果取反。
     */
    default int compare(IPhpData other) {
        return PhpComparison.compare(this, other);
    }

    /**
     * 获取可独立使用的副本。槽间按值赋值通过 {@link PhpValue#assign(PhpValue)} 处理共享。
     *
     * <p>不可变值返回自身；可变值允许返回浅复制结果，但必须保证修改新旧对象之间不互相影响。
     */
    IPhpData copy();

}
