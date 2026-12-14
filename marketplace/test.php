<?php
declare(strict_types=1);
require __DIR__ . '/feed.php';

$cases = [
    'first page has three items and a continuation' => function () {
        [$status, $page] = page('NORTH', '', 1);
        return $status === 200 && count($page['rows']) === 3 && $page['nextCursor'] === 'p2';
    },
    'second page throttles once' => fn() => page('NORTH','p2',1)[0] === 429,
    'retry returns the overlap exactly once' => function () {
        [, $a] = page('NORTH','',1);
        [$status,$b] = page('NORTH','p2',2);
        return $status === 200 && array_values(array_intersect($a['rows'],$b['rows'])) === [$a['rows'][2]];
    },
    'last page terminates traversal' => function () {
        [$status, $page] = page('NORTH','p3',1);
        return $status === 200 && array_key_exists('nextCursor',$page) && $page['nextCursor'] === null;
    },
    'unknown seller is not silently replaced' => fn() => page('NONE','',1)[0] === 404,
    'unsupported cursor is rejected' => fn() => page('NORTH','evil',1)[0] === 400,
    'two sellers have distinct orders' => fn() => page('NORTH','',1)[1]['rows'] !== page('SOUTH','',1)[1]['rows'],
];
$failures = 0;
foreach ($cases as $name => $test) {
    try {
        $ok = $test();
    } catch (Throwable $error) {
        $ok = false;
        echo $error->getMessage() . PHP_EOL;
    }
    $failures += (int) !$ok;
    echo ($ok ? 'PASS ' : 'FAIL ') . $name . PHP_EOL;
}
exit((int) ($failures > 0));
