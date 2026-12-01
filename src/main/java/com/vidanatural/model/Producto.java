package com.vidanatural.model;

public class Producto {
    private String codigo;
    private String descripcion;
    private Categoria categoria;
    private double precioUnitario;
    private double stockActual;
    private double stockMinimo;
    private boolean activo;

    public Producto() {
        this.activo = true;
    }

    public Producto(String codigo, String descripcion, Categoria categoria, double precioUnitario,
                    double stockActual, double stockMinimo, boolean activo) {
        this.codigo = codigo;
        this.descripcion = descripcion;
        this.categoria = categoria;
        this.precioUnitario = precioUnitario;
        this.stockActual = stockActual;
        this.stockMinimo = stockMinimo;
        this.activo = activo;
    }

    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Categoria getCategoria() { return categoria; }
    public void setCategoria(Categoria categoria) { this.categoria = categoria; }

    public double getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(double precioUnitario) { this.precioUnitario = precioUnitario; }

    public double getStockActual() { return stockActual; }
    public void setStockActual(double stockActual) { this.stockActual = stockActual; }

    public double getStockMinimo() { return stockMinimo; }
    public void setStockMinimo(double stockMinimo) { this.stockMinimo = stockMinimo; }

    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    /**
     * Regla de Negocio: Verifica si hay stock disponible para vender la cantidad solicitada.
     */
    public boolean tieneStockSuficiente(double cantidad) {
        return cantidad > 0.0 && this.stockActual >= cantidad;
    }

    /**
     * Descuenta del stock la cantidad vendida (validando que no quede negativo).
     */
    public void descontarStock(double cantidad) {
        if (cantidad <= 0.0) {
            throw new IllegalArgumentException("La cantidad a descontar debe ser mayor a cero");
        }
        if (this.stockActual < cantidad) {
            throw new IllegalStateException("Stock insuficiente para descontar " + cantidad + " del producto " + codigo);
        }
        double actualizado = this.stockActual - cantidad;
        this.stockActual = Math.round(actualizado * 1000.0) / 1000.0;
    }

    /**
     * Reingresa stock (por ejemplo en cancelaciones).
     */
    public void incrementarStock(double cantidad) {
        if (cantidad <= 0.0) {
            throw new IllegalArgumentException("La cantidad a incrementar debe ser mayor a cero");
        }
        double actualizado = this.stockActual + cantidad;
        this.stockActual = Math.round(actualizado * 1000.0) / 1000.0;
    }

    /**
     * Regla de Negocio (Gerente):
     * Verifica si el stock actual está por debajo del límite mínimo permitido.
     */
    public boolean estaDebajoStockMinimo() {
        return this.stockActual < this.stockMinimo;
    }

    /**
     * Alias compatible con el método anterior.
     */
    public boolean estaBajoStockMinimo() {
        return estaDebajoStockMinimo();
    }
}
