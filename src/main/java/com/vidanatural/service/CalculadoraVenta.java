package com.vidanatural.service;

import java.util.List;

import com.vidanatural.extension.PoliticaPrecio;
import com.vidanatural.extension.PoliticaPrecioEstandar;
import com.vidanatural.model.DetalleVenta;
import com.vidanatural.model.Producto;

/**
 * Módulo de cálculo para Ventas (V1).
 * Aísla la matemática y reglas numéricas de la venta con cantidades fraccionables (double).
 */
public class CalculadoraVenta {

    private final PoliticaPrecio politicaPrecio;

    public CalculadoraVenta() {
        this(new PoliticaPrecioEstandar());
    }

    public CalculadoraVenta(PoliticaPrecio politicaPrecio) {
        this.politicaPrecio = (politicaPrecio != null) ? politicaPrecio : new PoliticaPrecioEstandar();
    }

    public double calcularSubtotal(Producto producto, double cantidad) {
        if (producto == null || cantidad <= 0.0) {
            return 0.0;
        }
        double precioUnitario = politicaPrecio.calcularPrecioUnitario(producto, cantidad);
        return Math.round(precioUnitario * cantidad * 100.0) / 100.0;
    }

    public double calcularTotal(List<DetalleVenta> detalles) {
        if (detalles == null || detalles.isEmpty()) {
            return 0.0;
        }
        double total = 0.0;
        for (DetalleVenta d : detalles) {
            if (d != null) {
                total += d.getSubtotal();
            }
        }
        return Math.round(total * 100.0) / 100.0;
    }
}
