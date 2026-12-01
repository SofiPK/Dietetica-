package com.vidanatural.extension;

import com.vidanatural.model.Venta;

@FunctionalInterface
public interface HookPostVenta {
    void ejecutar(Venta venta);
}
