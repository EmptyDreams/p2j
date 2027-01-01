package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.PhpFrame;
import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/**
 * 可变的 PHP 变量值单元，数据与类型行为由 {@link IPhpData} 实现。
 *
 * <p>普通赋值使用 {@code lhs.assign(rhs)}。局部槽由所属帧管理持有，独立槽自行管理。
 * 按引用传参时，各自的槽通过 {@link #bind(PhpReference)} 绑定到同一引用容器。
 */
public final class PhpValue {

    private final @Nullable LocalSlots frame;
    private final int index;
    private ISlotContent content = PhpNull.INSTANCE;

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
    public PhpValue(@SuppressWarnings("NullableProblems") PhpFrame frame, int index) {
        this.frame = frame;
        this.frame.bindLocal(index);
        this.index = index;
    }

    private void ensureOpen() {
        if (frame != null) frame.ensureOpen();
    }

    private void install(ISlotContent next) {
        if (content == next) return;
        if (frame != null) {
            frame.updateLocal(index, next);
        } else {
            IShareable.replace(content, next);
        }
        content = next;
    }

    /** 借用当前值。需要独立保存时可赋给其他槽，或用 copy 获取副本。 */
    public IPhpData get() {
        ensureOpen();
        return content.read();
    }

    /** 普通写入保留已有的引用绑定。 */
    public void set(IPhpData value) {
        ensureOpen();
        install(content.write(value));
    }

    /** 从另一个 PHP 槽按值赋值，支持写时复制的值由两个槽共享。 */
    public void assign(PhpValue source) {
        IPhpData incoming = source.get();
        if (this == source) return;
        set(incoming.forAssignment());
    }

    /** 取得本槽的引用。按引用实参在求值时可用 frame.hold(slot.reference()) 保留绑定。 */
    public PhpReference reference() {
        ensureOpen();
        PhpReference reference = content.asReference();
        install(reference);
        return reference;
    }

    /** 对应 PHP 的引用赋值，替换当前名字的绑定。 */
    public void bind(PhpValue source) {
        ensureOpen();
        if (this != source) install(source.reference());
    }

    /** 形参绑定到实参求值时取得的引用。 */
    public void bind(PhpReference reference) {
        ensureOpen();
        install(Objects.requireNonNull(reference, "reference"));
    }

    /** 只解除本槽的持有，其他别名继续使用原来的引用。 */
    public void unset() {
        ensureOpen();
        install(PhpNull.INSTANCE);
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