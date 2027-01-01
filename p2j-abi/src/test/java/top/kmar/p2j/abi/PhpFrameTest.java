package top.kmar.p2j.abi;

import org.junit.jupiter.api.Test;
import top.kmar.p2j.abi.exceptions.PhpException;
import top.kmar.p2j.abi.values.PhpInt;
import top.kmar.p2j.abi.values.PhpNull;
import top.kmar.p2j.abi.values.PhpValue;
import top.kmar.p2j.abi.values.string.PhpString;

import static org.junit.jupiter.api.Assertions.*;

class PhpFrameTest {

    @Test
    void tracksEachLocalOnceAcrossAssignmentsAndClears() {
        PhpString first = new PhpString();
        PhpString second = new PhpString();
        try (PhpFrame frame = new PhpFrame(2)) {
            frame.setLocal(0, new PhpInt(42));
            frame.setLocal(0, first);
            frame.setLocal(0, first);
            assertTrue(first.isExclusive());
            frame.setLocal(1, first);
            assertFalse(first.isExclusive());
            frame.setLocal(0, second);
            assertTrue(first.isExclusive());
            assertTrue(second.isExclusive());
            frame.setLocal(0, PhpNull.INSTANCE);
            assertFalse(second.isExclusive());
            frame.clearLocal(1);
            frame.clearLocal(1);
            assertFalse(first.isExclusive());
        }
    }

    @Test
    void keepsEarlierArgumentStableWhileLaterArgumentWritesToSource() {
        PhpString original = new PhpString(new byte[] {'1', '2'});
        try (PhpFrame frame = new PhpFrame(2)) {
            frame.setLocal(0, original);
            int mark = frame.mark();
            PhpString argument = frame.hold(original);
            PhpString changed = original.set(0, (byte) '9');
            frame.setLocal(0, changed);
            assertEquals(12, argument.toLong());
            assertEquals(92, changed.toLong());

            // 模拟函数原样返回第一个实参，先登记接收槽，再释放临时持有。
            frame.setLocal(1, argument);
            frame.releaseTo(mark);
            assertSame(original, argument);
            assertTrue(original.isExclusive());
            assertTrue(changed.isExclusive());
        }
    }

    @Test
    void growsTemporaryStackAndReleasesOnlyTheRequestedRange() {
        PhpString outer = new PhpString();
        PhpString inner = new PhpString();
        try (PhpFrame frame = new PhpFrame(0)) {
            PhpInt number = new PhpInt(42);
            assertSame(number, frame.hold(number));
            assertEquals(0, frame.mark());
            frame.hold(outer);
            int mark = frame.mark();
            for (int i = 0; i < 64; i++) frame.hold(inner);
            assertEquals(mark + 64, frame.mark());
            frame.releaseTo(mark + 1);
            assertTrue(inner.isExclusive());
            frame.releaseTo(mark);
            assertFalse(inner.isExclusive());
            assertTrue(outer.isExclusive());
            frame.hold(outer);
            assertFalse(outer.isExclusive());
            frame.releaseTo(mark);
            assertTrue(outer.isExclusive());
        }
        assertFalse(outer.isExclusive());
    }

    @Test
    void catchAndFinallyKeepCompletedAssignmentsAndOuterTemporaries() {
        PhpString outer = new PhpString();
        PhpString local = new PhpString(new byte[] {'1'});
        try (PhpFrame frame = new PhpFrame(1)) {
            frame.hold(outer);
            int mark = frame.mark();
            try {
                frame.setLocal(0, local);
                frame.hold(local);
                throw new PhpException("Second argument failed");
            } catch (PhpException expected) {
                frame.releaseTo(mark);
                assertTrue(local.isExclusive());
                assertSame(local, local.set(0, (byte) '2'));
            } finally {
                frame.releaseTo(mark);
                assertEquals(2, local.toLong());
                assertTrue(outer.isExclusive());
            }
        }
    }

    @Test
    void exceptionalExitReleasesOnlyThisFramesHoldsAndCloseIsIdempotent() {
        PhpString shared = new PhpString();
        PhpValue caller = new PhpValue(shared);
        PhpFrame frame = new PhpFrame(2);
        assertThrows(PhpException.class, () -> {
            try (frame) {
                frame.setLocal(0, caller.get());
                frame.setLocal(1, shared);
                frame.hold(shared);
                throw new PhpException("Call failed");
            }
        });
        frame.close();
        assertTrue(shared.isExclusive());
        assertThrows(IllegalStateException.class, () -> frame.hold(shared));
        assertThrows(IllegalStateException.class, () -> frame.setLocal(0, shared));
        caller.unset();
        assertFalse(shared.isExclusive());
    }

    @Test
    void rejectsInvalidSlotsAndMarksBeforeChangingOwnership() {
        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new PhpFrame(-1));
        PhpString value = new PhpString();
        try (PhpFrame frame = new PhpFrame(1)) {
            assertThrows(IndexOutOfBoundsException.class, () -> frame.clearLocal(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> frame.setLocal(1, value));
            frame.hold(value);
            assertThrows(IllegalArgumentException.class, () -> frame.releaseTo(-1));
            assertThrows(IllegalArgumentException.class, () -> frame.releaseTo(2));
            assertEquals(1, frame.mark());
            assertTrue(value.isExclusive());
        }
    }
}