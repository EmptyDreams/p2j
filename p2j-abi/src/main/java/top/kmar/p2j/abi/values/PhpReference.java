package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** PHP 引用。所有绑定共享同一份可重新赋值的数据，容器的生命期独立于创建它的帧。 */
public final class PhpReference implements ISlotContent, IShareable {

    private int owners;
    /** 新建时已有数据、等待首次登记。最后一份持有释放后以 Java null 标记失效。 */
    private @Nullable IPhpData value;

    PhpReference(IPhpData value) {
        this.value = Objects.requireNonNull(value, "value");
    }

    @Override
    public IPhpData read() {
        if (value == null) throw new IllegalStateException("Reference has been released");
        return value;
    }

    @Override
    public PhpReference write(IPhpData value) {
        IPhpData previous = read();
        Objects.requireNonNull(value, "value");
        if (owners != 0) IShareable.replace(previous, value);
        this.value = value;
        return this;
    }

    @Override
    public PhpReference asReference() {
        read();
        return this;
    }

    /** 只有首个持有者需要为容器内的数据登记持有。 */
    @Override
    public PhpReference share() {
        if (owners == 0 && read() instanceof IShareable counted) counted.share();
        owners = Math.incrementExact(owners);
        return this;
    }

    @Override
    public void release() {
        if (owners == 0) throw new IllegalStateException("No reference owner to release");
        if (--owners == 0) {
            IPhpData previous = read();
            value = null;
            if (previous instanceof IShareable counted) counted.release();
        }
    }
}
