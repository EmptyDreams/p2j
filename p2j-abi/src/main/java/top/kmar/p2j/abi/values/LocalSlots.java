package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.Objects;

/**
 * 函数帧的局部持有记录。与 PhpValue 同包，已绑定槽的登记和更新仅在包内开放。
 * 由帧直接继承这些字段，每次调用只需创建一个帧对象。
 */
public abstract class LocalSlots {

    protected static final IShareable[] EMPTY = new IShareable[0];

    private final int localCount;
    // 编译器按编号顺序创建局部槽时，只需记录已分配的前缀长度。
    private int boundPrefix;
    private @Nullable BitSet otherBindings;
    private @Nullable IShareable[] locals = EMPTY;

    protected LocalSlots(int localCount) {
        if (localCount < 0) throw new IllegalArgumentException("Negative local count: " + localCount);
        this.localCount = localCount;
    }

    protected abstract void ensureOpen();

    /** 由 PhpValue 构造时登记。帧只记录编号和持有的数据，槽本身由调用方保存。 */
    final void bindLocal(int index) {
        checkUnbound(index);
        if (locals.length != 0 && locals[index] != null) {
            throw new IllegalStateException("Local already holds a value: " + index);
        }
        if (index == boundPrefix) {
            boundPrefix++;
        } else {
            if (otherBindings == null) otherBindings = new BitSet();
            otherBindings.set(index);
        }
    }

    private void checkUnbound(int index) {
        ensureOpen();
        Objects.checkIndex(index, localCount);
        if (index < boundPrefix || (otherBindings != null && otherBindings.get(index))) {
            throw new IllegalStateException("Local already bound to a PhpValue: " + index);
        }
    }

    /** 直接登记尚未绑定 PhpValue 的槽。已绑定的槽通过 PhpValue.set 写入。 */
    public final void setLocal(int index, ISlotContent value) {
        checkUnbound(index);
        replaceLocal(index, value);
    }

    /** 由所属槽在右侧求值成功后更新持有，写入基础值时释放旧持有。 */
    final void updateLocal(int index, ISlotContent value) {
        ensureOpen();
        replaceLocal(index, value);
    }

    private void replaceLocal(int index, ISlotContent value) {
        Objects.requireNonNull(value, "value");
        IShareable next = value instanceof IShareable shared ? shared : null;
        if (locals.length == 0) {
            if (next == null) return;
            locals = new IShareable[localCount];
        }
        IShareable previous = locals[index];
        if (previous == next) return;
        if (next != null) next.share();
        locals[index] = next;
        if (previous != null) previous.release();
    }

    public final void clearLocal(int index) {
        setLocal(index, PhpNull.INSTANCE);
    }

    protected final void releaseLocals() {
        for (IShareable local : locals) {
            if (local != null) local.release();
        }
        locals = EMPTY;
        otherBindings = null;
    }
}
