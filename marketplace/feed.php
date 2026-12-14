<?php
declare(strict_types=1);
/** Synthetic exports with one repeated order at a page boundary. */
function page(string $seller, string $cursor, int $attempt): array
{
    if (!in_array($seller, ['NORTH', 'SOUTH'], true)) {
        return [404, ['error' => 'Unknown seller']];
    }
    if ($cursor === 'p2' && $attempt === 1) {
        return [429, ['error' => 'Simulated throttling']];
    }
    $rows = file(__DIR__ . '/' . strtolower($seller) . '.csv', FILE_IGNORE_NEW_LINES);
    array_shift($rows); // Remove the header.
    return match ($cursor) {
        ''   => [200, ['rows' => array_slice($rows, 0, 3), 'nextCursor' => 'p2']],
        'p2' => [200, ['rows' => array_slice($rows, 2, 3), 'nextCursor' => 'p3']],
        'p3' => [200, ['rows' => array_slice($rows, 5),    'nextCursor' => null]],
        default => [400, ['error' => 'Unknown cursor']],
    };
}
