<?php
// Test oracle for PHP 8.5 x64. Requests contain two base64 byte strings.
if (PHP_MAJOR_VERSION !== 8 || PHP_MINOR_VERSION !== 5 || PHP_INT_SIZE !== 8) {
    fwrite(STDERR, "Expected PHP 8.5 x64\n");
    exit(2);
}
error_reporting(0);
while (($line = fgets(STDIN)) !== false) {
    $fields = explode("\t", rtrim($line, "\r\n"));
    $s = base64_decode($fields[0]);
    $t = base64_decode($fields[1]);
    try {
        $number = +$s;
        $kind = is_int($number) ? 'I' : 'D';
        $value = is_int($number) ? (string) $number : bin2hex(pack('E', $number));
    } catch (TypeError) {
        $kind = 'T';
        $value = '';
    }
    echo implode("\t", [
        is_numeric($s) ? '1' : '0',
        (string) (int) $s,
        bin2hex(pack('E', (float) $s)),
        $kind,
        $value,
        $s <=> $t,
        $s <=> 0,
        0 <=> $s,
        $s <=> 1.25,
        1.25 <=> $s
    ]), "\n";
}
