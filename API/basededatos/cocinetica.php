<?php
error_reporting(0);
ini_set('display_errors', 0);

class Cocinetica
{
    private $host;
    private $user;
    private $password;
    private $database;

    public function __construct()
    {
        $env = [];
        $envPathRoot = __DIR__ . '/../.env';
        $envPathLocal = __DIR__ . '/.env';

        if (file_exists($envPathRoot)) {
            $env = parse_ini_file($envPathRoot) ?: [];
        } elseif (file_exists($envPathLocal)) {
            $env = parse_ini_file($envPathLocal) ?: [];
        }

        $this->host = $env['DB_HOST'] ?? getenv('DB_HOST') ?: 'mariadb';
        $this->user = $env['DB_USER'] ?? getenv('DB_USER') ?: 'root';
        $this->password = $env['DB_PASS'] ?? getenv('DB_PASS') ?: '';
        $this->database = $env['DB_NAME'] ?? getenv('DB_NAME') ?: 'Cocinetica';
    }

    public function dameConexion()
    {
        $conn = new mysqli($this->host, $this->user, $this->password, $this->database);
        $conn->set_charset('utf8');
        if ($conn->connect_error) {
            die(json_encode(["error" => "Error al conectar con MYSQL: " . $conn->connect_error]));
        } else {
            return $conn;
        }
    }
}
?>
