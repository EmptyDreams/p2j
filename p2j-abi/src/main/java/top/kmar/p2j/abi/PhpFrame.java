package top.kmar.p2j.abi;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.utils.MathUtils;
import top.kmar.p2j.abi.values.IShareable;
import top.kmar.p2j.abi.values.ISlotContent;
import top.kmar.p2j.abi.values.PhpNull;
import top.kmar.p2j.abi.values.PhpValue;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Objects;

/**
 * 一次函数调用负责释放的持有记录。每个独立局部槽登记一次，临时值按求值顺序入栈。
 * 函数退出时调用 {@link #close()}，同帧的异常处理只需回退临时栈。
 */
public final class PhpFrame implements AutoCloseable {

    private static final IShareable[] EMPTY = new IShareable[0];

    private final int localCount;
    // 编译器按编号顺序创建局部槽时，只需记录已分配的前缀长度。
    private int boundPrefix;
    private @Nullable BitSet otherBindings;
    private @Nullable IShareable[] locals = EMPTY;
    private @Nullable IShareable[] temporaries = EMPTY;
    private int top;
    private boolean closed;

    public PhpFrame(int localCount) {
        if (localCount < 0) throw new IllegalArgumentException("Negative local count: " + localCount);
        this.localCount = localCount;
    }

    /** 在函数入口为指定编号创建唯一的局部槽。引用形参也有自己的槽。 */
    public PhpValue local(int index) {
        return new PhpValue(this, index);
    }

    /** 由 PhpValue 构造时登记。帧只记录编号和持有的数据，槽本身由调用方保存。 */
    public void bindLocal(int index) {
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
    public void setLocal(int index, ISlotContent value) {
        checkUnbound(index);
        updateLocal(index, value);
    }

    /** 由所属槽在右侧求值成功后更新持有，写入基础值时释放旧持有。 */
    public void updateLocal(int index, ISlotContent value) {
        ensureOpen();
        Objects.checkIndex(index, localCount);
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

    public void clearLocal(int index) {
        setLocal(index, PhpNull.INSTANCE);
    }

    /** 记录当前临时栈高度，供表达式结束或进入异常处理分支时使用。 */
    public int mark() {
        ensureOpen();
        return top;
    }

    /** 按值传参时保留求值结果，按引用传参时保留引用容器。 */
    public <T extends ISlotContent> T hold(T value) {
        ensureOpen();
        Objects.requireNonNull(value, "value");
        if (value instanceof IShareable counted) {
            if (top == temporaries.length) {
                //noinspection SuspiciousNameCombination
                int capacity = top == 0 ? 4 : MathUtils.increaseByHalf(top);
                temporaries = Arrays.copyOf(temporaries, capacity < 0 ? Integer.MAX_VALUE : capacity);
            }
            counted.share();
            temporaries[top++] = counted;
        }
        return value;
    }

    /** 释放标记之后的临时持有，保留已经完成的局部变量赋值。 */
    public void releaseTo(int mark) {
        ensureOpen();
        if (mark < 0 || mark > top) throw new IllegalArgumentException("Invalid temporary mark: " + mark);
        while (top > mark) {
            IShareable value = Objects.requireNonNull(temporaries[--top]);
            temporaries[top] = null;
            value.release();
        }
    }

    @Override
    public void close() {
        if (closed) return;
        releaseTo(0);
        for (IShareable local : locals) {
            if (local != null) local.release();
        }
        locals = EMPTY;
        temporaries = EMPTY;
        otherBindings = null;
        closed = true;
    }

    public void ensureOpen() {
        if (closed) throw new IllegalStateException("Frame is closed");
    }

}
