package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.PhpFrame;
import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/**
 * 可变的 PHP 变量值单元，数据与类型行为由 {@link IPhpData} 实现。
 *
 * <p>普通赋值使用 {@code lhs.assign(rhs)}。局部槽由所属帧管理持有，独立槽自行管理。
 * 按引用传参时共享同一槽，写入仍由该槽的所有者记账。
 */
public final class PhpValue {

    private final @Nullable PhpFrame frame;
    private final int index;
    private IPhpData value = PhpNull.INSTANCE;

    public PhpValue() {
        frame = null;
        index = -1;
    }

    /** 接收数据并为本槽登记持有。 */
    public PhpValue(IPhpData value) {
        this();
        set(value);
    }

    /** 由 {@link PhpFrame#local(int)} 创建，只在所属帧存活期间有效。 */
    public PhpValue(PhpFrame frame, int index) {
        frame.bindLocal(index);
        this.frame = frame;
        this.index = index;
    }

    /** 借用当前值。需要独立保存时可赋给其他槽，或用 copy 获取副本。 */
    public IPhpData get() {
        if (frame != null) frame.ensureOpen();
        return value;
    }

    /** 接收求值结果。写回自身、整串替换和未命中都按结果身份结算。 */
    public void set(IPhpData value) {
        if (frame != null) {
            frame.updateLocal(index, value);
        } else {
            Objects.requireNonNull(value, "value");
            if (this.value == value) return;
            if (value instanceof IRefCounted incoming) incoming.share();
            if (this.value instanceof IRefCounted outgoing) outgoing.release();
        }
        this.value = value;
    }

    /** 从另一个 PHP 槽按值赋值，支持写时复制的值由两个槽共享。 */
    public void assign(PhpValue source) {
        IPhpData incoming = source.get();
        if (this == source) return;
        set(incoming instanceof IRefCounted ? incoming : incoming.copy());
    }

    public void unset() {
        set(PhpNull.INSTANCE);
    }

    public boolean toBoolean() {
        return get().toBoolean();
    }

    public long toLong() {
        return get().toLong();
    }

    public double toDouble() {
        return get().toDouble();
    }

    public PhpString toPhpString() {
        return get().toPhpString();
    }

    /** PHP 8.5 的 {@code <=>}，不保证满足 Java 排序比较器的契约。 */
    public int compare(PhpValue other) {
        Objects.requireNonNull(other, "other");
        return get().compare(other.get());
    }

    /** Java 可读表示；PHP 字符串转换使用 toPhpString。 */
    @Override
    public String toString() {
        return "PhpValue[" + get() + "]";
    }

}
