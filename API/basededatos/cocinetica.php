<?php
error_reporting(0);
ini_set('display_errors', 0);

class Cocinetica
{
    private $host = 'mariadb'; //localhost
    private $user = 'root';
    private $password = "D9Qj6yGMdzEREcz";
    private $database = "Cocinetica";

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
