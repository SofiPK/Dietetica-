DROP DATABASE IF EXISTS vida_natural;

CREATE DATABASE vida_natural
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
USE vida_natural;

-- ============================================================
-- 1. TABLA: usuario
-- ============================================================
CREATE TABLE usuario (
    id              INT             NOT NULL AUTO_INCREMENT,
    nombre_usuario  VARCHAR(50)     NOT NULL,
    nombre          VARCHAR(100)    NOT NULL,
    apellido        VARCHAR(100)    NOT NULL,
    contrasena      VARCHAR(255)    NOT NULL, -- Hash seguro BCrypt
    rol             ENUM('ADMIN', 'GERENTE', 'EMPLEADO') NOT NULL,
    activo          TINYINT(1)      NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uq_nombre_usuario (nombre_usuario)
) ENGINE=InnoDB;

-- ============================================================
-- 2. TABLA: producto
-- ============================================================
CREATE TABLE producto (
    codigo          VARCHAR(30)     NOT NULL,
    descripcion     VARCHAR(200)    NOT NULL,
    categoria       VARCHAR(40)     NOT NULL DEFAULT 'OTRO',
    precio_unitario DECIMAL(10,2)   NOT NULL,
    stock_actual    DECIMAL(10,3)   NOT NULL DEFAULT 0.000,
    stock_minimo    DECIMAL(10,3)   NOT NULL DEFAULT 0.000,
    activo          TINYINT(1)      NOT NULL DEFAULT 1,
    PRIMARY KEY (codigo),
    CONSTRAINT chk_precio       CHECK (precio_unitario >= 0.00),
    CONSTRAINT chk_stock_actual CHECK (stock_actual    >= 0.000),
    CONSTRAINT chk_stock_minimo CHECK (stock_minimo    >= 0.000)
) ENGINE=InnoDB;

-- ============================================================
-- 3. TABLA: cliente
-- ============================================================
CREATE TABLE cliente (
    id                  INT             NOT NULL AUTO_INCREMENT,
    dni_cuit            VARCHAR(20)     NULL,
    nombre              VARCHAR(100)    NOT NULL,
    apellido            VARCHAR(100)    NOT NULL,
    telefono            VARCHAR(30)     NULL,
    email               VARCHAR(120)    NULL,
    activo              TINYINT(1)      NOT NULL DEFAULT 1,
    fecha_alta          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_cliente_dni_cuit (dni_cuit)
) ENGINE=InnoDB;

-- ============================================================
-- 4. TABLA: venta
-- ============================================================
CREATE TABLE venta (
    id              INT             NOT NULL AUTO_INCREMENT,
    fecha           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    importe_total   DECIMAL(10,2)   NOT NULL,
    medio_pago      ENUM('EFECTIVO', 'TRANSFERENCIA', 'DEBITO_CREDITO') NOT NULL DEFAULT 'EFECTIVO',
    estado          ENUM('PENDIENTE', 'CONFIRMADA', 'CANCELADA') NOT NULL DEFAULT 'CONFIRMADA',
    usuario_id      INT             NOT NULL,
    cliente_id      INT             NULL,
    PRIMARY KEY (id),
    KEY idx_venta_fecha (fecha),
    CONSTRAINT chk_venta_total CHECK (importe_total >= 0.00),
    FOREIGN KEY (usuario_id) REFERENCES usuario(id),
    FOREIGN KEY (cliente_id) REFERENCES cliente(id)
) ENGINE=InnoDB;

-- ============================================================
-- 5. TABLA: detalle_venta
-- ============================================================
CREATE TABLE detalle_venta (
    id                  INT             NOT NULL AUTO_INCREMENT,
    venta_id            INT             NOT NULL,
    producto_codigo     VARCHAR(30)     NOT NULL,
    cantidad            DECIMAL(10,3)   NOT NULL,
    precio_unitario     DECIMAL(10,2)   NOT NULL,
    subtotal            DECIMAL(10,2)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_detalle_venta_id (venta_id),
    CONSTRAINT chk_detalle_cantidad CHECK (cantidad > 0.000),
    CONSTRAINT chk_detalle_precio   CHECK (precio_unitario >= 0.00),
    CONSTRAINT chk_detalle_subtotal CHECK (subtotal >= 0.00),
    FOREIGN KEY (venta_id)        REFERENCES venta(id),
    FOREIGN KEY (producto_codigo) REFERENCES producto(codigo)
) ENGINE=InnoDB;

-- ============================================================
-- EXTENSIONES FUTURAS (Escalabilidad prevista — fuera de alcance actual):
-- - Módulos de caja y movimiento_caja (asociables vía hook post-venta)
-- - Módulos de promocion y promocion_producto (política de precios extensible)
-- - Módulos de proveedor y compra (reposición de stock)
-- ============================================================

-- ============================================================
-- DATOS INICIALES (MOCKS DE PRUEBA)
-- Claves de prueba: admin01 / admin123 | gerente01 / gerente123 | emp01 / emp123
-- ============================================================
INSERT INTO usuario (nombre_usuario, nombre, apellido, contrasena, rol) VALUES
('admin01',   'Juan',  'García',    '$2a$10$9in42BSm4fv2e9g.CDO40uYWMrfm5Rzjz52snPYvMJoOdpk7oKgWK', 'ADMIN'),
('gerente01', 'Laura', 'Fernández', '$2a$10$3xOX83Nz22GcyFAr3vQ1/eesmrV1FralSSeLgwOhHa4OwlgcdeWTq', 'GERENTE'),
('emp01',     'Sofía', 'Méndez',    '$2a$10$OFe2s8/Fl1.APK.Jdl89KuOgVp52Lkvx7qLwK.vg3dG39kXBTlMqO', 'EMPLEADO');

INSERT INTO producto (codigo, descripcion, categoria, precio_unitario, stock_actual, stock_minimo, activo) VALUES
('AV001', 'Avena arrollada tradicional 500g', 'CEREAL', 1200.00, 45.000, 10.000, 1),
('AV002', 'Avena instantánea orgánica 500g', 'CEREAL', 1450.00, 8.000, 12.000, 1),
('SE001', 'Semillas de chía x 250g', 'SEMILLA', 1800.00, 30.000, 8.000, 1),
('SE002', 'Semillas de lino dorado x 250g', 'SEMILLA', 1350.00, 5.000, 10.000, 1),
('FS001', 'Nueces mariposa extra light x 250g', 'FRUTO_SECO', 3900.00, 22.000, 6.000, 1),
('FS002', 'Almendras non parell x 250g', 'FRUTO_SECO', 4500.00, 4.000, 8.000, 1),
('LE001', 'Lentejas turcas x 500g', 'LEGUMBRE', 1600.00, 35.000, 10.000, 1),
('SU001', 'Proteína vegetal arveja y arroz 500g', 'SUPLEMENTO', 12500.00, 12.000, 5.000, 1);

INSERT INTO cliente (dni_cuit, nombre, apellido, telefono, email, activo) VALUES
('30123456', 'María',  'López', '2914112233', 'maria.lopez@email.com',  1),
('27987654', 'Carlos', 'Pérez', '2915445566', 'carlos.perez@email.com', 1);

INSERT INTO venta (fecha, importe_total, medio_pago, estado, usuario_id, cliente_id) VALUES
(NOW(), 5100.00, 'EFECTIVO', 'CONFIRMADA', 1, 1);

INSERT INTO detalle_venta (venta_id, producto_codigo, cantidad, precio_unitario, subtotal) VALUES
(1, 'AV001', 1.000, 1200.00, 1200.00),
(1, 'FS001', 1.000, 3900.00, 3900.00);
