package com.vidanatural.model;

public class DetalleVenta {
    private int id;
    private int ventaId;
    private String productoCodigo;
    private Producto producto; // Referencia opcional para interfaz/reportes
    private double cantidad;
    private double precioUnitario;
    private double subtotal;

    public DetalleVenta() {}

    public DetalleVenta(String productoCodigo, double cantidad, double precioUnitario) {
        this.productoCodigo = productoCodigo;
        this.cantidad = cantidad;
        this.precioUnitario = precioUnitario;
        calcularSubtotal(precioUnitario);
    }

    public DetalleVenta(int id, int ventaId, String productoCodigo, double cantidad, double subtotal) {
        this.id = id;
        this.ventaId = ventaId;
        this.productoCodigo = productoCodigo;
        this.cantidad = cantidad;
        this.subtotal = subtotal;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getVentaId() { return ventaId; }
    public void setVentaId(int ventaId) { this.ventaId = ventaId; }

    public String getProductoCodigo() { return productoCodigo; }
    public void setProductoCodigo(String productoCodigo) { this.productoCodigo = productoCodigo; }

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    public double getCantidad() { return cantidad; }
    public void setCantidad(double cantidad) { this.cantidad = cantidad; }

    public double getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(double precioUnitario) { this.precioUnitario = precioUnitario; }

    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = subtotal; }

    public double calcularSubtotal() {
        return calcularSubtotal(this.precioUnitario);
    }

    public double calcularSubtotal(double precioUnitario) {
        this.precioUnitario = precioUnitario;
        double bruto = this.cantidad * precioUnitario;
        this.subtotal = Math.round(bruto * 100.0) / 100.0;
        return this.subtotal;
    }
}
