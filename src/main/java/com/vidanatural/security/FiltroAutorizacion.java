package com.vidanatural.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.vidanatural.model.Usuario;

public class FiltroAutorizacion {

    private final Map<String, Usuario> sesionesActivas = new ConcurrentHashMap<>();

    public void registrarSesion(String tokenSesion, Usuario usuario) {
        if (tokenSesion != null && !tokenSesion.isBlank() && usuario != null && usuario.isActivo()) {
            sesionesActivas.put(tokenSesion, usuario);
        }
    }

    public void cerrarSesion(String tokenSesion) {
        if (tokenSesion != null) {
            sesionesActivas.remove(tokenSesion);
        }
    }

    public Usuario resolverSesion(String tokenSesion) {
        if (tokenSesion == null || tokenSesion.isBlank()) {
            throw new SeguridadException(401, "Sesión no válida o ausente");
        }
        Usuario usuario = sesionesActivas.get(tokenSesion);
        if (usuario == null || !usuario.isActivo()) {
            throw new SeguridadException(401, "Usuario no autenticado o inactivo");
        }
        return usuario;
    }

    public void exigirRoles(Usuario usuario, Rol... rolesPermitidos) {
        if (usuario == null) {
            throw new SeguridadException(401, "No autenticado");
        }
        if (!usuario.tieneRol(rolesPermitidos)) {
            throw new SeguridadException(403, "Acceso denegado para el rol " + usuario.getRol());
        }
    }

    public static class SeguridadException extends RuntimeException {
        private final int codigoHttp;

        public SeguridadException(int codigoHttp, String mensaje) {
            super(mensaje);
            this.codigoHttp = codigoHttp;
        }

        public int getCodigoHttp() {
            return codigoHttp;
        }
    }
}
