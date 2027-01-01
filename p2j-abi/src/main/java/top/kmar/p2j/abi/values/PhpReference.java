package top.kmar.p2j.abi.values;

import java.util.Objects;

/** PHP 引用。所有绑定共享同一份可重新赋值的数据，容器的生命期独立于创建它的帧。 */
public final class PhpReference implements ISlotContent, IShareable {

    private int owners;
    private IPhpData value;

    PhpReference(IPhpData value) {
        this.value = Objects.requireNonNull(value, "value");
    }

    @Override
    public IPhpData read() {
        return value;
    }

    @Override
    public PhpReference write(IPhpData value) {
        Objects.requireNonNull(value, "value");
        if (owners != 0) IShareable.replace(this.value, value);
        this.value = value;
        return this;
    }

    @Override
    public PhpReference asReference() {
        return this;
    }

    /** 只有首个持有者需要为容器内的数据登记持有。 */
    @Override
    public PhpReference share() {
        if (owners == 0 && value instanceof IRefCounted counted) counted.share();
        owners = Math.incrementExact(owners);
        return this;
    }

    @Override
    public void release() {
        if (owners == 0) throw new IllegalStateException("No reference owner to release");
        if (--owners == 0 && value instanceof IRefCounted counted) counted.release();
    }
}
