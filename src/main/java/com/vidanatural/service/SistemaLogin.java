package com.vidanatural.service;

import com.vidanatural.dao.UsuarioDAO;
import com.vidanatural.model.Usuario;

public class SistemaLogin {
    private final UsuarioDAO usuarioDAO;

    public SistemaLogin() {
        this.usuarioDAO = new UsuarioDAO();
    }

    public SistemaLogin(UsuarioDAO usuarioDAO) {
        this.usuarioDAO = (usuarioDAO != null) ? usuarioDAO : new UsuarioDAO();
    }

    public Usuario autenticar(String nombreUsuario, String contrasena) throws Exception {
        if (nombreUsuario == null || nombreUsuario.isBlank() || contrasena == null || contrasena.isEmpty()) {
            return null;
        }
        Usuario usuario = usuarioDAO.buscarPorNombreUsuario(nombreUsuario.trim());
        if (usuario == null || !usuario.isActivo() || usuario.getRol() == null) {
            return null;
        }
        if (!usuario.validarContrasena(contrasena)) {
            return null;
        }
        return usuario;
    }
}
