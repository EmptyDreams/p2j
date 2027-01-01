package top.kmar.p2j.abi.values.string;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.kmar.p2j.abi.exceptions.PhpTypeError;
import top.kmar.p2j.abi.values.IPhpData;
import top.kmar.p2j.abi.values.PhpFloat;
import top.kmar.p2j.abi.values.PhpInt;
import top.kmar.p2j.abi.values.PhpNull;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PhpStringNumericTest {

    private static final String ORACLE = "php85-numeric-oracle.php";

    // 用提前保存的 PHP 8.5.13 运行结果检查同样的字符串。
    // 检查的内容包括：字符串算不算数字，转成整数或小数后是什么值，以及两个值比较时谁大谁小。
    // 转换后的数字类型也要一致，小数在计算机里保存的每一位都要相同。
    // 答案已经保存在测试文件中，所以电脑上没有安装 PHP 也能运行这个测试。
    @Test
    void matchesFixedPhp85ResultsWithoutRequiringPhp() throws Exception {
        try (var input = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                getClass().getResourceAsStream("php85-numeric.tsv")), StandardCharsets.UTF_8))) {
            for (String line : input.lines().filter(s -> !s.startsWith("#")).toList()) {
                String[] fields = line.split("\t", -1);
                assertOracle(fields[0] + "\t" + fields[1], String.join("\t", List.of(fields).subList(2, 12)));
            }
        }
    }

    // 检查把字符串转成小数时，程序有没有按数字的特点选择合适的处理方式。
    // "1" 和 long 范围内的整数先按整数处理；"12.34"、".5"、"1e20" 等走快速计算。
    // "1e23"、"1e-300"、超出 long 范围的整数等，需要走更仔细的计算来保证精度。
    // "-0e999999999999" 虽然指数很大，仍应直接按零处理。
    // 这里检查的是选择了哪种处理方式，转换出来的值是否正确由其他测试检查。
    @Test
    void routesCommonNumbersThroughAllocationFreeArithmetic() {
        for (String value : List.of("1", "1234567890123456", "9223372036854775807", "-9223372036854775808")) {
            assertPath(value, PhpStringNumeric.DoublePath.INTEGER);
        }
        for (String value : List.of("12.34", "-0.001", ".5", "1.", "1e20", "1e-22", "1e22",
                "  +123.45tail")) {
            assertPath(value, PhpStringNumeric.DoublePath.FAST);
        }
        for (String value : List.of("1234567890123456.0", "999999999999999.0e1", "1e23", "1e-23",
                "1e-300", "1e309", "9223372036854775808")) {
            assertPath(value, PhpStringNumeric.DoublePath.SLOW);
        }
        assertPath("999999999999999e22", PhpStringNumeric.DoublePath.FAST);
        assertPath("-0e999999999999", PhpStringNumeric.DoublePath.ZERO);
    }

    // long 的最大值、最小值，以及紧挨着它们的整数，都要原样转换，不能丢掉最后几位。
    // 例如 "9223372036854775806" 必须得到这个整数本身，不能先转成小数而变成 9223372036854775807。
    @Test
    void keepsLongBoundaryIntegersExact() {
        assertEquals(Long.MAX_VALUE - 1, string("9223372036854775806").toLong());
        assertEquals(Long.MAX_VALUE, string("9223372036854775807").toLong());
        assertEquals(Long.MIN_VALUE, string("-9223372036854775808").toLong());
        assertEquals(Long.MIN_VALUE + 1, string("-9223372036854775807").toLong());
    }

    // 数字超出 long 范围、但转成 double 后仍是有限数时，toLong 应返回对应的最大值或最小值。
    // 例如 "9223372036854775808" 得到 Long.MAX_VALUE，"-9223372036854775809" 得到 Long.MIN_VALUE。
    // 也检查更长的整数和指数写法，防止溢出后绕回成符号相反的数。
    @Test
    void capsFiniteLongOverflowAtSignedLimits() {
        for (String value : List.of("9223372036854775808", "18446744073709551616",
                "1e19", "1.7976931348623157e308")) {
            assertEquals(Long.MAX_VALUE, string(value).toLong(), value);
        }
        for (String value : List.of("-9223372036854775809", "-18446744073709551616",
                "-1e19", "-1.7976931348623157e308")) {
            assertEquals(Long.MIN_VALUE, string(value).toLong(), value);
        }
    }

    // "1e309" 先转成正无穷，按 PHP 8.5 的规则，字符串的整数强转此时返回 0。
    // 负无穷也返回 0，不能像有限数超出 long 范围那样返回整数上下限。
    // 同时检查长到会被解析器限制大小的指数，确保它也遵守这个规则。
    @Test
    void returnsZeroWhenLongConversionOverflowsDouble() {
        for (String value : List.of("1e309", "-1e309", "1e999999999999", "-1e999999999999")) {
            assertEquals(0L, string(value).toLong(), value);
        }
    }

    // toLong 直接丢掉小数部分，方向朝向 0：12.99 得到 12，-12.99 得到 -12，不能四舍五入。
    // 绝对值不足 1 时得到 0；有指数时先算指数，如 "199e-2" 表示 1.99，最后得到 1。
    // 开头有空白、数字后面有多余文字时，仍按开头能读出的数字转换。
    @Test
    void truncatesFractionalPartsTowardZero() {
        assertEquals(12L, string("12.99").toLong());
        assertEquals(-12L, string("-12.99").toLong());
        assertEquals(0L, string(".99").toLong());
        assertEquals(0L, string("-.99").toLong());
        assertEquals(199L, string("1.99e2").toLong());
        assertEquals(-199L, string("-1.99e2").toLong());
        assertEquals(1L, string("199e-2").toLong());
        assertEquals(-1L, string("-199e-2").toLong());
        assertEquals(12L, string("  +12.99tail").toLong());
        assertEquals(-12L, string("  -12.99tail").toLong());
    }

    // 带小数点或指数的字符串会先转成 double，再转成 long，期间可能已经损失整数精度。
    // "9007199254740993.0" 和 "9007199254740993e0" 因此都得到 9007199254740992，负数也一样。
    // "9223372036854775806.0" 则会先被舍入到 long 上限以外，最终得到 Long.MAX_VALUE。
    @Test
    void roundsFloatingStringsBeforeConvertingToLong() {
        assertEquals(9007199254740992L, string("9007199254740993.0").toLong());
        assertEquals(-9007199254740992L, string("-9007199254740993.0").toLong());
        assertEquals(9007199254740992L, string("9007199254740993e0").toLong());
        assertEquals(-9007199254740992L, string("-9007199254740993e0").toLong());
        assertEquals(Long.MAX_VALUE, string("9223372036854775806.0").toLong());
    }

    // "-0e0"、"-0e+100" 等指数写法仍是负零，指数很大或很小也不能把负号丢掉。
    // 对应的不带负号的写法应保持正零，不能因为处理负零而把两者混淆。
    // 同时检查直接转成 double 和自动选择数字类型的 toNumber，后者应返回保留零符号的 PhpFloat。
    @Test
    void preservesZeroSignsInExponentNotation() {
        for (String value : List.of("0e0", "0.0e0", "0e+100", "0.000e-100",
                "0e999999999999", "0e-999999999999")) {
            assertFloatingBits(value, 0x0000000000000000L);
            assertFloatingBits("-" + value, 0x8000000000000000L);
        }
    }

    // "-1e-324" 原本不是零，但它太小，转成 double 后只能得到负零，仍要保留负号。
    // 也检查更小的数，以及对应的正数；直接转换和 toNumber 都要保留正确的零符号。
    @Test
    void preservesZeroSignsWhenSmallNumbersUnderflow() {
        for (String value : List.of("1e-324", "1e-4000", "1e-999999999999")) {
            assertFloatingBits(value, 0x0000000000000000L);
            assertFloatingBits("-" + value, 0x8000000000000000L);
        }
    }

    // "2.2250738585072011e-308" 应得到最大的次正规数，也就是刚好比最小正规 double 小一格的数。
    // 末尾改成 "...2012e-308" 后，应跨过边界，得到最小正规数；"...2014e-308" 也得到它。
    // 次正规数是 double 表示极小数时使用的一种形式。这里检查正负两侧，差最后一位也算失败。
    @Test
    void roundsCorrectlyAtTheNormalAndSubnormalBoundary() {
        assertFloatingBits("2.2250738585072011e-308", 0x000fffffffffffffL);
        assertFloatingBits("-2.2250738585072011e-308", 0x800fffffffffffffL);
        assertFloatingBits("2.2250738585072012e-308", 0x0010000000000000L);
        assertFloatingBits("-2.2250738585072012e-308", 0x8010000000000000L);
        assertFloatingBits("2.2250738585072014e-308", 0x0010000000000000L);
    }

    // "1.0000000000000002" 应得到紧挨着 1.0 的下一个 double，不能因为只读了前几位就变成 1.0。
    // 负数也要保留同样的精度；直接转换和 toNumber 都检查完整的 64 位结果。
    @Test
    void keepsTheRepresentableDoubleImmediatelyAboveOne() {
        assertFloatingBits("1.0000000000000002", 0x3ff0000000000001L);
        assertFloatingBits("-1.0000000000000002", 0xbff0000000000001L);
    }

    // 十进制的 0.1 无法用 double 精确表示，应选择离它最近的值，不能只用一个宽松误差判断“差不多”。
    // "0.10000000000000001" 也应得到同一个值；"0.10000000000000002" 则应得到再大一格的值。
    // 同时检查 -0.1，防止正确舍入后又把符号处理错。
    @Test
    void roundsOneTenthToTheNearestRepresentableDouble() {
        assertFloatingBits("0.1", 0x3fb999999999999aL);
        assertFloatingBits("-0.1", 0xbfb999999999999aL);
        assertFloatingBits("0.10000000000000001", 0x3fb999999999999aL);
        assertFloatingBits("0.10000000000000002", 0x3fb999999999999bL);
    }

    // "4.9406564584124654e-324" 应得到 double 能表示的最小正数，不能提前变成 0。
    // "2.4703282292062327e-324" 略小于它的一半，应舍入成 0；末位改成 8 后略大于一半，应得到最小正数。
    // 负数也检查相同边界，其中舍入成零时应保留负号。
    @Test
    void roundsCorrectlyBetweenZeroAndTheSmallestSubnormal() {
        assertFloatingBits("4.9406564584124654e-324", 0x0000000000000001L);
        assertFloatingBits("-4.9406564584124654e-324", 0x8000000000000001L);
        assertFloatingBits("2.4703282292062327e-324", 0x0000000000000000L);
        assertFloatingBits("-2.4703282292062327e-324", 0x8000000000000000L);
        assertFloatingBits("2.4703282292062328e-324", 0x0000000000000001L);
        assertFloatingBits("-2.4703282292062328e-324", 0x8000000000000001L);
    }

    // 数字正好落在两个 double 中间时，要选二进制末位为 0 的那个，不能一律向较大或较小的数舍入。
    // 第一个中点应选 1.0，第二个中点则应选较大的数，覆盖两个方向。
    // 也检查只比第一个中点小一点和大一点的长数字，防止忽略末尾数字而选错方向。
    @Test
    void roundsExactHalfwayValuesToEven() {
        assertFloatingBits("1.00000000000000011102230246251565404236316680908203124", 0x3ff0000000000000L);
        assertFloatingBits("1.00000000000000011102230246251565404236316680908203125", 0x3ff0000000000000L);
        assertFloatingBits("1.00000000000000011102230246251565404236316680908203126", 0x3ff0000000000001L);
        assertFloatingBits("1.00000000000000033306690738754696212708950042724609375", 0x3ff0000000000002L);
    }

    // "-0" 和 "-0.0" 转成小数后都要保留负号；自动选择数字类型时，前者是整数，后者是小数。
    // "-abc" 没有可转换的数字，转成小数应得到正零。
    // "123 " 末尾有空格，仍是完整的数字字符串，转成整数得到 123。
    // 指数部分即使写了一万个 9，字符串也仍符合数字格式；末尾再加一个 x，就不符合了。
    @Test
    void preservesNegativeZeroAndSeparatesDetectionFromConversion() {
        assertEquals(0x8000000000000000L, Double.doubleToRawLongBits(string("-0").toDouble()));
        assertEquals(0x8000000000000000L, Double.doubleToRawLongBits(string("-0.0").toDouble()));
        assertInstanceOf(PhpInt.class, string("-0").toNumber());
        assertInstanceOf(PhpFloat.class, string("-0.0").toNumber());
        assertEquals(0L, Double.doubleToRawLongBits(string("-abc").toDouble()));
        assertTrue(string("123 \t\r\n\f\u000b").isNumeric());
        assertFalse(string("123 \t\0").isNumeric());
        assertEquals(123, string("123 ").toLong());
        assertTrue(string("1e" + "9".repeat(10000)).isNumeric());
        assertFalse(string("1e" + "9".repeat(10000) + "x").isNumeric());
    }

    // 缓冲区里存着 "12" 时，只能读出这两个字符并得到整数 12，不能把预留空间也当成内容。
    // 比较原始字节时，0xFF（255）要排在 0x7F（127）后面，不能因为 Java 的 byte 有符号而排反。
    // "12\0" 比 "12" 多一个零字节，应判为更大，不能把零字节误当成字符串结尾。
    // 给 compareLoose 传入 Java 的 null 时，应抛出 NullPointerException。
    @Test
    void observesEffectiveBytesAndUnsignedBinaryOrder() {
        PhpString bytes = new PhpString().insert(new PhpString(new byte[] {'1', '2'}), 0);
        var parsed = PhpStringNumeric.scan(bytes);
        assertEquals(2, parsed.end());
        assertEquals(12, parsed.longValue());
        assertEquals(1, new PhpString(new byte[] {(byte) 0xff}).compare(new PhpString(new byte[] {0x7f})));
        assertEquals(1, string("12\0").compare(string("12")));
        assertThrows(NullPointerException.class, () -> string("1").compareLoose(null));
    }

    @Test
    void comparesNumbersAndStringsUsingPhp85Rules() {
        assertEquals(0, string("42 \t").compare(string("42")));
        assertEquals(0, new PhpInt(42).compare(string("42 \t")));
        assertEquals(-1, new PhpInt(0).compare(string("foo")));
        assertEquals(-1, new PhpInt(42).compare(string("42foo")));
        assertEquals(-1, new PhpFloat(1e-5).compare(string("1.0E-5tail")));
        assertEquals(1, string("-0tail").compare(new PhpFloat(-0.0)));
        assertEquals(0, new PhpFloat(Double.POSITIVE_INFINITY).compare(string("INF")));
        assertEquals(1, new PhpFloat(Double.NaN).compare(string("NAN")));
        assertEquals(1, string("0").compare(new PhpFloat(Double.NaN)));
    }

    @Test
    void castsFloatsUsingPhp85Defaults() {
        assertEquals(1, new PhpFloat(1.5).toLong());
        assertEquals(Long.MIN_VALUE, new PhpFloat(0x1.0p63).toLong());
        assertEquals(7766279631452241920L, new PhpFloat(1e20).toLong());
        assertEquals(-7766279631452241920L, new PhpFloat(-1e20).toLong());
        assertEquals(0, new PhpFloat(Double.POSITIVE_INFINITY).toLong());
        assertEquals(0, new PhpFloat(Double.NEGATIVE_INFINITY).toLong());
        assertEquals(0, new PhpFloat(Double.NaN).toLong());
        assertEquals(0, new PhpFloat(1e-4).toPhpString().compareBytes(string("0.0001")));
        assertEquals(0, new PhpFloat(1e-5).toPhpString().compareBytes(string("1.0E-5")));
        assertEquals(0, new PhpFloat(1e14).toPhpString().compareBytes(string("1.0E+14")));
        assertEquals(0, new PhpFloat(-0.0).toPhpString().compareBytes(string("-0")));
    }

    // 新建的字符串应为空；空字符串和 "0" 转成布尔值都是 false。
    // "1"、"00"、"abc"，甚至只含一个零字节的字符串，都不为空，转成布尔值都应是 true。
    // 用字节数组创建字符串后，再把原数组里的 "12" 改成 "92"，字符串仍应保留 "12"。
    // 字符串 "12" 与 PHP 的 null 值比较时，应判为更大。
    @Test
    void constructsStringsAndConvertsBooleansCorrectly() {
        assertTrue(new PhpString().isEmpty());
        assertFalse(new PhpString().toBoolean());
        assertFalse(string("0").toBoolean());
        for (String value : List.of("1", "00", "abc", "\0")) {
            assertFalse(string(value).isEmpty());
            assertTrue(string(value).toBoolean());
        }
        byte[] source = {'1', '2'};
        PhpString value = new PhpString(source);
        source[0] = '9';
        assertEquals(12, value.toLong());
        assertEquals(1, value.compare(PhpNull.INSTANCE));
    }

    // 把同样的一万多组字符串分别交给本项目和真正的 PHP，逐条比较处理结果。
    // 输入包括很长的数字、带空白或多余字符的数字，以及容易出现小数舍入误差的值。
    // 检查它们算不算数字、转换后的值和类型，以及比较大小的结果是否完全一致。
    // 这个测试需要本机安装 64 位 PHP 8.5；没有安装或版本不符时跳过。
    @Test
    void differentiatesAtLeastTenThousandInputsAgainstLocalPhp(@TempDir Path temporary) throws Exception {
        String executable = System.getenv().getOrDefault("P2J_PHP_EXECUTABLE", "php");
        try {
            Process version = new ProcessBuilder(executable, "-n", "-r",
                    "echo PHP_MAJOR_VERSION, '.', PHP_MINOR_VERSION, ':', PHP_INT_SIZE;")
                    .redirectErrorStream(true).start();
            try (var versionOutput = version.inputReader()) {
                assertTrue(version.waitFor(10, TimeUnit.SECONDS), "PHP version check timed out");
                assumeTrue(version.exitValue() == 0 && versionOutput.readAllLines().equals(List.of("8.5:8")),
                        "Differential test requires PHP 8.5 x64; set P2J_PHP_EXECUTABLE");
            } finally {
                version.destroyForcibly();
            }
        } catch (java.io.IOException missingPhp) {
            assumeTrue(false, "PHP not installed; fixed PHP fixtures still run");
        }

        Path script = temporary.resolve(ORACLE);
        try (var resource = Objects.requireNonNull(getClass().getResourceAsStream(ORACLE))) {
            Files.copy(resource, script);
        }
        List<String> inputs = randomInputs();
        List<String> requests = new ArrayList<>();
        Random random = new Random(7234);
        for (String input : inputs) {
            requests.add(encode(input) + "\t" + encode(inputs.get(random.nextInt(inputs.size()))));
        }
        Process oracle = new ProcessBuilder(executable, "-n", script.toString()).redirectErrorStream(true).start();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var output = workers.submit(() -> {
                try (var reader = oracle.inputReader(StandardCharsets.UTF_8)) {
                    return reader.readAllLines();
                }
            });
            var writer = workers.submit(() -> {
                try (var stdin = oracle.outputWriter(StandardCharsets.UTF_8)) {
                    for (String request : requests) {
                        stdin.write(request);
                        stdin.newLine();
                    }
                }
                return null;
            });
            try {
                assertTrue(oracle.waitFor(60, TimeUnit.SECONDS), "PHP differential oracle timed out");
                writer.get(5, TimeUnit.SECONDS);
                List<String> results = output.get(5, TimeUnit.SECONDS);
                assertEquals(0, oracle.exitValue(), String.join("\n", results));
                assertEquals(requests.size(), results.size());
                for (int i = 0; i < requests.size(); ++i) {
                    assertOracle(requests.get(i), results.get(i));
                }
            } finally {
                oracle.destroyForcibly();
            }
        }
    }

    private static List<String> randomInputs() {
        Random random = new Random(720034);
        List<String> inputs = new ArrayList<>();
        String[] exponents = {"", "e", "e+", "e-", "e0", "e22", "e-22", "e23", "e-23", "e309",
                "e-324", "e19999", "e20000", "e999999999999", "e-999999999999"};
        String[] suffixes = {"", "", " ", "x", "\0", "\0abc", ".", "e+"};
        String[] whitespace = {"", " ", "\t\r\n\u000b\f", "\0", "\u00a0"};
        for (int i = 0; i < 10000; ++i) {
            int count = i % 2 == 0 ? 1 + random.nextInt(15) : 16 + random.nextInt(100);
            StringBuilder digits = new StringBuilder();
            for (int j = 0; j < count; ++j) {
                digits.append((char) ('0' + random.nextInt(10)));
            }
            if (random.nextBoolean()) {
                digits.insert(random.nextInt(count + 1), '.');
            }
            String exponent = i % 3 == 0 ? "e" + (random.nextInt(801) - 400)
                    : exponents[random.nextInt(exponents.length)];
            inputs.add(whitespace[random.nextInt(whitespace.length)]
                    + (random.nextBoolean() ? "-" : "+") + "0".repeat(random.nextInt(4)) + digits
                    + exponent + suffixes[random.nextInt(suffixes.length)]);
        }
        // 全部精确十进制中点及相邻值，验证长输入不能只比较已截断的前缀。
        for (int i = 0; i < 100; ++i) {
            double value = Double.longBitsToDouble(random.nextLong() & 0x7fefffffffffffffL);
            BigDecimal lower = new BigDecimal(value);
            BigDecimal upper = new BigDecimal(Math.nextUp(value));
            // 除以 2 总能得到有限小数，这里需要保留精确的中点。
            //noinspection BigDecimalMethodWithoutRoundingCalled
            BigDecimal midpoint = lower.add(upper).divide(BigDecimal.valueOf(2));
            BigDecimal epsilon = BigDecimal.ONE.scaleByPowerOfTen(-midpoint.scale() - 1);
            inputs.add(midpoint.toPlainString());
            inputs.add(midpoint.subtract(epsilon).toPlainString());
            inputs.add(midpoint.add(epsilon).toPlainString());
        }
        inputs.add("0." + "0".repeat(19998) + "1e20000"); // PHP 的指数截断先于小数位抵消。
        inputs.add("0." + "0".repeat(19999) + "1e20000");
        return inputs;
    }

    private static void assertOracle(String request, String output) {
        String[] operands = request.split("\t", -1);
        String[] fields = output.split("\t", -1);
        assertEquals(10, fields.length, output);
        PhpString left = new PhpString(Base64.getDecoder().decode(operands[0]));
        PhpString right = new PhpString(Base64.getDecoder().decode(operands[1]));
        String context = "input(base64)=" + operands[0];
        assertEquals(fields[0].equals("1"), left.isNumeric(), context + " isNumeric");
        assertEquals(Long.parseLong(fields[1]), left.toLong(), context + " toLong");
        assertEquals(Long.parseUnsignedLong(fields[2], 16), Double.doubleToRawLongBits(left.toDouble()), context + " toDouble");
        if (fields[3].equals("T")) {
            assertThrows(PhpTypeError.class, left::toNumber, context + " non-numeric arithmetic conversion");
        } else {
            IPhpData number = left.toNumber();
            if (fields[3].equals("I")) {
                assertInstanceOf(PhpInt.class, number, context + " number type");
                assertEquals(Long.parseLong(fields[4]), number.toLong(), context + " number value");
            } else {
                assertInstanceOf(PhpFloat.class, number, context + " number type");
                assertEquals(Long.parseUnsignedLong(fields[4], 16), Double.doubleToRawLongBits(number.toDouble()), context + " number value");
            }
        }
        assertEquals(Integer.parseInt(fields[5]), left.compare(right), context + " string compare, right=" + operands[1]);
        assertEquals(Integer.parseInt(fields[6]), left.compare(new PhpInt(0)), context + " string/int");
        assertEquals(Integer.parseInt(fields[7]), new PhpInt(0).compare(left), context + " int/string");
        assertEquals(Integer.parseInt(fields[8]), left.compare(new PhpFloat(1.25)), context + " string/float");
        assertEquals(Integer.parseInt(fields[9]), new PhpFloat(1.25).compare(left), context + " float/string");
    }

    private static void assertPath(String value, PhpStringNumeric.DoublePath expected) {
        assertEquals(expected, PhpStringNumeric.scan(new PhpString(value.getBytes(StandardCharsets.US_ASCII))).doublePath(), value);
    }

    // 预期的 64 位结果已用 PHP 8.5.13 x64 核对。
    private static void assertFloatingBits(String value, long expectedBits) {
        PhpString input = string(value);
        assertTrue(input.isNumeric(), value + " isNumeric");
        assertEquals(expectedBits, Double.doubleToRawLongBits(input.toDouble()), value + " toDouble bits");
        PhpFloat number = assertInstanceOf(PhpFloat.class, input.toNumber(), value + " toNumber type");
        assertEquals(expectedBits, Double.doubleToRawLongBits(number.toDouble()), value + " toNumber bits");
    }

    private static PhpString string(String value) {
        return new PhpString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
