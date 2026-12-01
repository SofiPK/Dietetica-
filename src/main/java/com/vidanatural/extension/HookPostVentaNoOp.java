package com.vidanatural.extension;

import com.vidanatural.model.Venta;

public class HookPostVentaNoOp implements HookPostVenta {
    @Override
    public void ejecutar(Venta venta) {
        // Sin operación en V1: gancho listo para caja/movimientos futuros sin tocar GestorVentas
    }
}
