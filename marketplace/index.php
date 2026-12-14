<?php
declare(strict_types=1);
require __DIR__ . '/feed.php';

header('Content-Type: application/json');
header('Cache-Control: no-store');
if ($_SERVER['REQUEST_METHOD'] !== 'GET' || parse_url($_SERVER['REQUEST_URI'], PHP_URL_PATH) !== '/orders') {
    http_response_code(404);
    echo json_encode(['error' => 'Unknown route']);
    exit;
}

$seller = $_GET['seller'] ?? '';
$cursor = $_GET['cursor'] ?? '';
$attempt = (int) ($_SERVER['HTTP_X_DEMO_ATTEMPT'] ?? 1);
if (!is_string($seller) || !is_string($cursor) || $attempt < 1) {
    http_response_code(400);
    echo json_encode(['error' => 'Invalid request']);
    exit;
}

[$status, $payload] = page($seller, $cursor, $attempt);
http_response_code($status);
if ($status === 429) {
    header('Retry-After: 0');
}
echo json_encode($payload, JSON_THROW_ON_ERROR);
