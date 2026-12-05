<?php
namespace App\Services\B3;

use App\Support\B3\B3Exception;

/** Pure rules shared by import and planning. B2 stores signed 32-bit lengths. */
final class SimplePlanRules
{
    public const MAX = 2147483647;
    public static function fail(string $message, string $code = 'PLAN_INVALID', int $status = 422): never
    {
        throw B3Exception::make($code, $message, $status);
    }
    public static function integer(mixed $value, int $min = 1): int
    {
        if ((!is_int($value) && !is_string($value)) || !preg_match('/^[0-9]+$/D', (string)$value)
            || (float)$value > self::MAX || (int)$value < $min) {
            self::fail('Giá trị phải là số nguyên hợp lệ (tối đa 2.147.483.647).');
        }
        return (int)$value;
    }
    public static function cuts(mixed $value): array
    {
        if (!is_string($value) || strlen($value) > 20000) self::fail('Chuỗi chiều dài cắt không hợp lệ.');
        // Match B2: remove whitespace, trim trailing semicolons, retain every valid segment.
        $compact = rtrim(preg_replace('/\s+/u', '', $value) ?? $value, ';');
        if ($compact === '') return [];
        $tokens = explode(';', $compact);
        if (count($tokens) > 2000) self::fail('Quá nhiều đoạn cắt trong một nhóm.');
        $values = array_map(fn($v) => self::integer(str_starts_with($v, '+') ? substr($v, 1) : $v), $tokens);
        if (array_sum($values) > self::MAX) self::fail('Tổng chiều dài cắt quá lớn.');
        return $values;
    }
    public static function nextSuffix(string $base, array $codes): int
    {
        $max = 0;
        foreach ($codes as $code) {
            if (!preg_match('/^'.preg_quote($base, '/').'_([0-9]+)$/iD', trim($code), $m)) continue;
            if ((float)$m[1] >= self::MAX) self::fail('Không còn hậu tố hợp lệ.');
            $max = max($max, (int)$m[1]);
        }
        return $max + 1;
    }
    public static function code(string $base, mixed $suffix, int $minimum): string
    {
        $n = self::integer($suffix);
        if ($n < $minimum) self::fail('Hậu tố phải từ '.str_pad((string)$minimum, 2, '0', STR_PAD_LEFT).' trở lên. Vui lòng cập nhật.', 'STALE_SUFFIX', 409);
        return $base.'_'.str_pad((string)$n, 2, '0', STR_PAD_LEFT);
    }
}
