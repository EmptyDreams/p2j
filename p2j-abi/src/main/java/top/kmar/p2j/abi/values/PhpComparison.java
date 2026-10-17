package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

import java.util.Objects;

/** PHP 7.2 的跨类型比较规则，不可作为 Java 排序比较器使用。 */
final class PhpComparison {

    private PhpComparison() {
    }

    static int compare(IPhpData left, IPhpData right) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");

        switch (left) {
            // int 与 int：精确比较 64 位整数，不转为浮点数。
            case PhpInt a when right instanceof PhpInt b -> {
                return Long.compare(a.value(), b.value());
            }
            // float 与 float：包含 NaN、无穷大和正负零。
            case PhpFloat a when right instanceof PhpFloat b -> {
                return compareDoubles(a.value(), b.value());
            }
            // string 与 string：完整数字字符串走数字比较，否则按字节比较。
            case PhpString a when right instanceof PhpString b -> {
                return a.compareLoose(b);
            }
            // null 与 string 的特殊规则优先于通用布尔转换。
            case PhpNull _ when right instanceof PhpString b -> {
                return b.isEmpty() ? 0 : -1;
            }
            // 否则继续向下执行
            default -> {}
        }

        if (right instanceof PhpNull && left instanceof PhpString a) {
            return a.isEmpty() ? 0 : 1;
        }
        // null 小于对象，优先于对象的转换或自定义比较。
        if (left instanceof PhpNull && right instanceof PhpObject) {
            return -1;
        }
        if (right instanceof PhpNull && left instanceof PhpObject) {
            return 1;
        }
        // 对象比较保持左右顺序，混合类型暂未实现。
        if (left instanceof PhpObject || right instanceof PhpObject) {
            if (left instanceof PhpObject a && right instanceof PhpObject b) {
                return a.compare(b);
            }
            throw new UnsupportedOperationException("PHP object comparison with other types is not implemented");
        }

        // 排除上述特殊组合后，涉及 null 或 bool 的值转换为布尔值比较。
        if (left instanceof PhpNull || right instanceof PhpNull
                || left instanceof PhpBoolean || right instanceof PhpBoolean) {
            return Boolean.compare(left.toBoolean(), right.toBoolean());
        }
        if (left instanceof PhpArray a && right instanceof PhpArray b) {
            return a.compare(b);
        }
        // array 大于 int/float/string/resource，包括空数组。
        if (left instanceof PhpArray) {
            return 1;
        }
        if (right instanceof PhpArray) {
            return -1;
        }

        // 字符串使用数字前缀，资源使用 ID；只有双方都是整数时才精确比较。
        boolean leftInteger = isIntegerNumeric(left);
        boolean rightInteger = isIntegerNumeric(right);
        if (leftInteger && rightInteger) {
            return Long.compare(left.toLong(), right.toLong());
        }
        return compareDoubles(left.toDouble(), right.toDouble());
    }

    private static boolean isIntegerNumeric(IPhpData operand) {
        return switch (operand) {
            case PhpInt ignored -> true;
            case PhpFloat ignored -> false;
            case PhpResource ignored -> true;
            case PhpString s -> s.isIntegerNumeric();
            default -> throw new IllegalStateException("Unsupported PHP value type: " + operand.getClass().getName());
        };
    }

    private static int compareDoubles(double left, double right) {
        if (left == right) {
            return 0;
        }
        double difference = left - right;
        // PHP 的差值归一化在 difference 为 NaN 时返回 1。
        //noinspection UseCompareMethod
        return difference < 0.0 ? -1 : difference == 0.0 ? 0 : 1;
    }

}