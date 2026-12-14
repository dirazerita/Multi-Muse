<?php
// Multi-Muse Web: sinkron opsional ke hosting sendiri.
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id
//
// File ini hanya menyimpan daftar akun, catatan, kuota yang dicatat manual dan
// kartu teks. Tidak ada cookie, kata sandi situs AI, atau sesi login yang
// disimpan atau diteruskan.
declare(strict_types=1);

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: no-referrer');

function out(int $code, array $body): void
{
    http_response_code($code);
    echo json_encode($body, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

// Hanya halaman Multi-Muse sendiri yang mengirim header ini (penangkal CSRF sederhana).
if (($_SERVER['HTTP_X_MULTI_MUSE'] ?? '') !== '1') {
    out(400, ['error' => 'Permintaan tidak sah.']);
}

$cfgFile = __DIR__ . '/config.php';
$cfg = is_file($cfgFile) ? (require $cfgFile) : null;
if (!is_array($cfg)) {
    $cfg = null;
}
$dataDir = rtrim((string)($cfg['data_dir'] ?? (__DIR__ . '/data')), '/\\');
$authFile = $dataDir . '/auth.json';
$storeFile = $dataDir . '/store.json';
$rateFile = $dataDir . '/ratelimit.json';
$hasAuth = is_file($authFile);
$allowSetup = $cfg !== null && !empty($cfg['allow_setup']) && !$hasAuth;

$https = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off')
    || (($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '') === 'https');
$path = rtrim(str_replace('\\', '/', dirname($_SERVER['SCRIPT_NAME'] ?? '/')), '/') . '/';
session_name('mmweb');
session_set_cookie_params([
    'lifetime' => 60 * 60 * 24 * 30,
    'path' => $path,
    'secure' => $https,
    'httponly' => true,
    'samesite' => 'Strict',
]);
ini_set('session.gc_maxlifetime', (string)(60 * 60 * 24 * 30));
ini_set('session.use_strict_mode', '1');
session_start();

$action = (string)($_GET['a'] ?? '');
$method = $_SERVER['REQUEST_METHOD'] ?? 'GET';

function body(): array
{
    $raw = file_get_contents('php://input', false, null, 0, 3_000_000);
    if ($raw === false || $raw === '') {
        return [];
    }
    $v = json_decode($raw, true);
    return is_array($v) ? $v : [];
}

function ensureDataDir(string $dir): void
{
    if (!is_dir($dir) && !mkdir($dir, 0750, true) && !is_dir($dir)) {
        out(500, ['error' => 'Folder data tidak bisa dibuat. Periksa izin folder di hosting.']);
    }
    $ht = $dir . '/.htaccess';
    if (!is_file($ht)) {
        @file_put_contents($ht, "Require all denied\n<IfModule !mod_authz_core.c>\nDeny from all\n</IfModule>\n");
    }
}

function writeJson(string $file, array $value): void
{
    $tmp = $file . '.tmp' . bin2hex(random_bytes(4));
    if (file_put_contents($tmp, json_encode($value, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES), LOCK_EX) === false) {
        out(500, ['error' => 'Gagal menulis data di server.']);
    }
    @chmod($tmp, 0640);
    if (!rename($tmp, $file)) {
        @unlink($tmp);
        out(500, ['error' => 'Gagal menyimpan data di server.']);
    }
}

function readJson(string $file): ?array
{
    if (!is_file($file)) {
        return null;
    }
    $v = json_decode((string)file_get_contents($file), true);
    return is_array($v) ? $v : null;
}

function loggedIn(bool $hasAuth): bool
{
    return $hasAuth && !empty($_SESSION['mm_ok']);
}

function requirePost(string $method): void
{
    if ($method !== 'POST') {
        out(405, ['error' => 'Metode tidak didukung.']);
    }
}

function clientIp(): string
{
    return substr((string)($_SERVER['REMOTE_ADDR'] ?? 'unknown'), 0, 64);
}

/** Maksimal 10 percobaan gagal per 15 menit per alamat IP. */
function tooManyFailures(string $rateFile): bool
{
    $r = readJson($rateFile) ?? [];
    $ip = clientIp();
    $since = time() - 900;
    $hits = array_values(array_filter($r[$ip] ?? [], static fn($t) => is_int($t) && $t > $since));
    return count($hits) >= 10;
}

function recordFailure(string $rateFile): void
{
    $r = readJson($rateFile) ?? [];
    $since = time() - 900;
    foreach ($r as $k => $list) {
        $r[$k] = array_values(array_filter((array)$list, static fn($t) => is_int($t) && $t > $since));
        if (!$r[$k]) {
            unset($r[$k]);
        }
    }
    $r[clientIp()][] = time();
    writeJson($rateFile, $r);
}

switch ($action) {
    case 'status':
        out(200, [
            'configured' => $hasAuth,
            'setup' => $allowSetup,
            'loggedIn' => loggedIn($hasAuth),
        ]);

    case 'setup':
        requirePost($method);
        if (!$allowSetup) {
            out(403, ['error' => 'Pembuatan kata sandi tidak diizinkan. Periksa allow_setup di config.php.']);
        }
        $pass = (string)(body()['password'] ?? '');
        if (strlen($pass) < 8 || strlen($pass) > 200) {
            out(400, ['error' => 'Kata sandi harus 8 sampai 200 karakter.']);
        }
        ensureDataDir($dataDir);
        writeJson($authFile, ['hash' => password_hash($pass, PASSWORD_DEFAULT), 'createdAt' => time()]);
        session_regenerate_id(true);
        $_SESSION['mm_ok'] = true;
        out(200, ['ok' => true]);

    case 'login':
        requirePost($method);
        if (!$hasAuth) {
            out(403, ['error' => 'Kata sandi sinkron belum dibuat.']);
        }
        ensureDataDir($dataDir);
        if (tooManyFailures($rateFile)) {
            out(429, ['error' => 'Terlalu banyak percobaan. Coba lagi 15 menit lagi.']);
        }
        $auth = readJson($authFile);
        $pass = (string)(body()['password'] ?? '');
        if (!$auth || !is_string($auth['hash'] ?? null) || !password_verify($pass, $auth['hash'])) {
            recordFailure($rateFile);
            usleep(400000);
            out(401, ['error' => 'Kata sandi salah.']);
        }
        session_regenerate_id(true);
        $_SESSION['mm_ok'] = true;
        out(200, ['ok' => true]);

    case 'logout':
        requirePost($method);
        $_SESSION = [];
        session_destroy();
        out(200, ['ok' => true]);

    case 'load':
        if (!loggedIn($hasAuth)) {
            out(401, ['error' => 'Belum masuk.']);
        }
        $s = readJson($storeFile);
        out(200, ['rev' => (int)($s['rev'] ?? 0), 'data' => $s['data'] ?? null]);

    case 'save':
        requirePost($method);
        if (!loggedIn($hasAuth)) {
            out(401, ['error' => 'Belum masuk.']);
        }
        $b = body();
        $d = is_array($b['data'] ?? null) ? $b['data'] : [];
        $data = [
            'accounts' => array_slice(array_values(array_filter((array)($d['accounts'] ?? []), 'is_array')), 0, 500),
            'cards' => array_slice(array_values(array_filter((array)($d['cards'] ?? []), 'is_array')), 0, 200),
        ];
        if (strlen((string)json_encode($data)) > 2_000_000) {
            out(413, ['error' => 'Data terlalu besar.']);
        }
        ensureDataDir($dataDir);
        $lock = fopen($dataDir . '/store.lock', 'c');
        if ($lock === false || !flock($lock, LOCK_EX)) {
            out(500, ['error' => 'Server sibuk, coba lagi.']);
        }
        $cur = readJson($storeFile);
        $rev = (int)($cur['rev'] ?? 0);
        $base = (int)($b['baseRev'] ?? 0);
        if ($base !== -1 && $base !== $rev) {
            flock($lock, LOCK_UN);
            out(409, ['error' => 'Data di server sudah berubah.', 'rev' => $rev]);
        }
        $rev++;
        writeJson($storeFile, ['rev' => $rev, 'savedAt' => time(), 'data' => $data]);
        flock($lock, LOCK_UN);
        out(200, ['rev' => $rev]);

    default:
        out(404, ['error' => 'Aksi tidak dikenal.']);
}
