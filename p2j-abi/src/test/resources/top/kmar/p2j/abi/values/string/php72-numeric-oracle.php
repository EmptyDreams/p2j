<?php
// Test oracle only: php-7.2.34, x64. Requests contain two base64 byte strings.
if (PHP_VERSION !== '7.2.34' || PHP_INT_SIZE !== 8) {
    fwrite(STDERR, "Expected PHP 7.2.34 x64\n");
    exit(2);
}
error_reporting(0);
while (($line = fgets(STDIN)) !== false) {
    $fields = explode("\t", rtrim($line, "\r\n"));
    $s = base64_decode($fields[0]);
    $t = base64_decode($fields[1]);
    $number = +$s;
    $integer = is_int($number);
    echo implode("\t", [
        is_numeric($s) ? '1' : '0',
        (string) (int) $s,
        bin2hex(pack('E', (float) $s)),
        $integer ? 'I' : 'D',
        $integer ? (string) $number : bin2hex(pack('E', $number)),
        $s <=> $t,
        $s <=> 0,
        0 <=> $s,
        $s <=> 1.25,
        1.25 <=> $s
    ]), "\n";
}
