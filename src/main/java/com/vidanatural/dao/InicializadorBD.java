package com.vidanatural.dao;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.mindrot.jbcrypt.BCrypt;

/**
 * Se asegura de que la base de datos 'vida_natural', sus tablas núcleo V1 y datos iniciales existan.
 * Incluye migración segura desde el esquema V0 (perfil -> rol, INT -> DECIMAL(10,3)).
 */
public class InicializadorBD {

    private static final String URL_BASE = "jdbc:mysql://localhost:3306/?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true";
    private static final String URL_DB = "jdbc:mysql://localhost:3306/vida_natural?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true";
    private static final String USUARIO = "root";
    private static final String CONTRASENA = "12345678";

    public static void inicializar() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");

            try (Connection conn = DriverManager.getConnection(URL_BASE, USUARIO, CONTRASENA);
                 Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS vida_natural CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;");
            }

            try (Connection conn = DriverManager.getConnection(URL_DB, USUARIO, CONTRASENA);
                 Statement stmt = conn.createStatement()) {

                // 1. Tabla usuario (V1)
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS usuario (" +
                    "  id INT NOT NULL AUTO_INCREMENT," +
                    "  nombre_usuario VARCHAR(50) NOT NULL," +
                    "  nombre VARCHAR(100) NOT NULL," +
                    "  apellido VARCHAR(100) NOT NULL," +
                    "  contrasena VARCHAR(255) NOT NULL," +
                    "  rol ENUM('ADMIN', 'GERENTE', 'EMPLEADO') NOT NULL," +
                    "  activo TINYINT(1) NOT NULL DEFAULT 1," +
                    "  PRIMARY KEY (id)," +
                    "  UNIQUE KEY uq_nombre_usuario (nombre_usuario)" +
                    ") ENGINE=InnoDB;"
                );

                migrarUsuarioV0aV1(conn, stmt);

                // 2. Tabla producto (V1)
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS producto (" +
                    "  codigo VARCHAR(30) NOT NULL," +
                    "  descripcion VARCHAR(200) NOT NULL," +
                    "  categoria VARCHAR(40) NOT NULL DEFAULT 'OTRO'," +
                    "  precio_unitario DECIMAL(10,2) NOT NULL," +
                    "  stock_actual DECIMAL(10,3) NOT NULL DEFAULT 0.000," +
                    "  stock_minimo DECIMAL(10,3) NOT NULL DEFAULT 0.000," +
                    "  activo TINYINT(1) NOT NULL DEFAULT 1," +
                    "  PRIMARY KEY (codigo)" +
                    ") ENGINE=InnoDB;"
                );

                migrarColumnasDecimalesProducto(stmt);

                // 3. Tabla cliente (V1)
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS cliente (" +
                    "  id INT NOT NULL AUTO_INCREMENT," +
                    "  dni_cuit VARCHAR(20) NULL," +
                    "  nombre VARCHAR(100) NOT NULL," +
                    "  apellido VARCHAR(100) NOT NULL," +
                    "  telefono VARCHAR(30) NULL," +
                    "  email VARCHAR(120) NULL," +
                    "  activo TINYINT(1) NOT NULL DEFAULT 1," +
                    "  fecha_alta DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                    "  PRIMARY KEY (id)," +
                    "  UNIQUE KEY uq_cliente_dni_cuit (dni_cuit)" +
                    ") ENGINE=InnoDB;"
                );

                // 4. Tabla venta (V1)
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS venta (" +
                    "  id INT NOT NULL AUTO_INCREMENT," +
                    "  fecha DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                    "  importe_total DECIMAL(10,2) NOT NULL," +
                    "  medio_pago ENUM('EFECTIVO', 'TRANSFERENCIA', 'DEBITO_CREDITO') NOT NULL DEFAULT 'EFECTIVO'," +
                    "  estado ENUM('PENDIENTE', 'CONFIRMADA', 'CANCELADA') NOT NULL DEFAULT 'CONFIRMADA'," +
                    "  usuario_id INT NOT NULL," +
                    "  cliente_id INT NULL," +
                    "  PRIMARY KEY (id)," +
                    "  KEY idx_venta_fecha (fecha)," +
                    "  FOREIGN KEY (usuario_id) REFERENCES usuario(id)," +
                    "  FOREIGN KEY (cliente_id) REFERENCES cliente(id)" +
                    ") ENGINE=InnoDB;"
                );

                agregarColumnaSiNoExiste(conn, "venta", "medio_pago", "ENUM('EFECTIVO', 'TRANSFERENCIA', 'DEBITO_CREDITO') NOT NULL DEFAULT 'EFECTIVO'");
                agregarColumnaSiNoExiste(conn, "venta", "cliente_id", "INT NULL");

                // 5. Tabla detalle_venta (V1)
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS detalle_venta (" +
                    "  id INT NOT NULL AUTO_INCREMENT," +
                    "  venta_id INT NOT NULL," +
                    "  producto_codigo VARCHAR(30) NOT NULL," +
                    "  cantidad DECIMAL(10,3) NOT NULL," +
                    "  precio_unitario DECIMAL(10,2) NOT NULL," +
                    "  subtotal DECIMAL(10,2) NOT NULL," +
                    "  PRIMARY KEY (id)," +
                    "  KEY idx_detalle_venta_id (venta_id)," +
                    "  FOREIGN KEY (venta_id) REFERENCES venta(id)," +
                    "  FOREIGN KEY (producto_codigo) REFERENCES producto(codigo)" +
                    ") ENGINE=InnoDB;"
                );

                agregarColumnaSiNoExiste(conn, "detalle_venta", "precio_unitario", "DECIMAL(10,2) NOT NULL DEFAULT 0.00");
                stmt.executeUpdate("ALTER TABLE detalle_venta MODIFY COLUMN cantidad DECIMAL(10,3) NOT NULL;");

                // ============================================================
                // DATOS INICIALES V1 (con hash BCrypt real)
                // ============================================================
                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM usuario;")) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        insertarUsuarioInicial(conn, "admin01", "Juan", "García", "admin123", "ADMIN");
                        insertarUsuarioInicial(conn, "gerente01", "Laura", "Fernández", "gerente123", "GERENTE");
                        insertarUsuarioInicial(conn, "emp01", "Sofía", "Méndez", "emp123", "EMPLEADO");
                        System.out.println("Usuarios iniciales V1 creados.");
                    }
                }

                reemplazarHashesEjemploSiExisten(conn);

                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM producto;")) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        stmt.executeUpdate(
                            "INSERT INTO producto (codigo, descripcion, categoria, precio_unitario, stock_actual, stock_minimo, activo) VALUES " +
                            "('AV001', 'Avena arrollada tradicional 500g', 'CEREAL', 1200.00, 45.000, 10.000, 1)," +
                            "('AV002', 'Avena instantánea orgánica 500g', 'CEREAL', 1450.00, 8.000, 12.000, 1)," +
                            "('SE001', 'Semillas de chía x 250g', 'SEMILLA', 1800.00, 30.000, 8.000, 1)," +
                            "('SE002', 'Semillas de lino dorado x 250g', 'SEMILLA', 1350.00, 5.000, 10.000, 1)," +
                            "('FS001', 'Nueces mariposa extra light x 250g', 'FRUTO_SECO', 3900.00, 22.000, 6.000, 1)," +
                            "('FS002', 'Almendras non parell x 250g', 'FRUTO_SECO', 4500.00, 4.000, 8.000, 1)," +
                            "('LE001', 'Lentejas turcas x 500g', 'LEGUMBRE', 1600.00, 35.000, 10.000, 1)," +
                            "('SU001', 'Proteína vegetal arveja y arroz 500g', 'SUPLEMENTO', 12500.00, 12.000, 5.000, 1);"
                        );
                        System.out.println("Productos iniciales cargados.");
                    }
                }

                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM cliente;")) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        stmt.executeUpdate(
                            "INSERT INTO cliente (dni_cuit, nombre, apellido, telefono, email, activo) VALUES " +
                            "('30123456', 'María', 'López', '2914112233', 'maria.lopez@email.com', 1)," +
                            "('27987654', 'Carlos', 'Pérez', '2915445566', 'carlos.perez@email.com', 1);"
                        );
                        System.out.println("Clientes iniciales cargados.");
                    }
                }

                System.out.println("Base de datos 'vida_natural' (V1) verificada y lista.");
            }
        } catch (Exception e) {
            System.err.println("Advertencia al inicializar BD: " + e.getMessage());
        }
    }

    private static void migrarUsuarioV0aV1(Connection conn, Statement stmt) throws SQLException {
        agregarColumnaSiNoExiste(conn, "usuario", "activo", "TINYINT(1) NOT NULL DEFAULT 1");
        boolean tienePerfil = existeColumna(conn, "usuario", "perfil");
        boolean tieneRol = existeColumna(conn, "usuario", "rol");

        if (tienePerfil && !tieneRol) {
            stmt.executeUpdate("ALTER TABLE usuario ADD COLUMN rol ENUM('ADMIN', 'GERENTE', 'EMPLEADO') NOT NULL DEFAULT 'EMPLEADO' AFTER contrasena;");
            stmt.executeUpdate("UPDATE usuario SET rol = CASE WHEN perfil = 'ADMINISTRATIVO' THEN 'ADMIN' WHEN perfil = 'GERENTE' THEN 'GERENTE' ELSE 'EMPLEADO' END;");
            stmt.executeUpdate("ALTER TABLE usuario DROP COLUMN perfil;");
        }
    }

    private static void migrarColumnasDecimalesProducto(Statement stmt) throws SQLException {
        stmt.executeUpdate("ALTER TABLE producto MODIFY COLUMN stock_actual DECIMAL(10,3) NOT NULL DEFAULT 0.000;");
        stmt.executeUpdate("ALTER TABLE producto MODIFY COLUMN stock_minimo DECIMAL(10,3) NOT NULL DEFAULT 0.000;");
    }

    private static void insertarUsuarioInicial(Connection conn, String user, String nombre, String apellido, String passPlano, String rol) throws SQLException {
        String sql = "INSERT INTO usuario (nombre_usuario, nombre, apellido, contrasena, rol, activo) VALUES (?, ?, ?, ?, ?, 1)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user);
            ps.setString(2, nombre);
            ps.setString(3, apellido);
            ps.setString(4, BCrypt.hashpw(passPlano, BCrypt.gensalt()));
            ps.setString(5, rol);
            ps.executeUpdate();
        }
    }

    private static void reemplazarHashesEjemploSiExisten(Connection conn) throws SQLException {
        String[][] reemplazos = {
            { "$2a$10$ejemploHashAdminReemplazar", "admin123" },
            { "$2a$10$ejemploHashGerenteReemplazar", "gerente123" },
            { "$2a$10$ejemploHashEmpleadoReemplazar", "emp123" }
        };
        String sql = "UPDATE usuario SET contrasena = ? WHERE contrasena = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (String[] par : reemplazos) {
                ps.setString(1, BCrypt.hashpw(par[1], BCrypt.gensalt()));
                ps.setString(2, par[0]);
                ps.executeUpdate();
            }
        }
    }

    private static boolean existeColumna(Connection conn, String tabla, String columna) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getColumns("vida_natural", null, tabla, columna)) {
            return rs.next();
        }
    }

    private static void agregarColumnaSiNoExiste(Connection conn, String tabla, String columna, String definicion) throws SQLException {
        if (!existeColumna(conn, tabla, columna)) {
            try (Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("ALTER TABLE " + tabla + " ADD COLUMN " + columna + " " + definicion + ";");
            }
        }
    }
}
