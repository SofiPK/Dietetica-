package com.vidanatural.service;

import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

import com.vidanatural.dao.UsuarioDAO;
import com.vidanatural.model.Usuario;
import com.vidanatural.security.Rol;

public class GestorUsuarios {

    private static final Pattern SOLO_LETRAS = Pattern.compile("^[\\p{L} ]+$");

    private final UsuarioDAO usuarioDAO;

    public GestorUsuarios() {
        this.usuarioDAO = new UsuarioDAO();
    }

    public GestorUsuarios(UsuarioDAO usuarioDAO) {
        this.usuarioDAO = (usuarioDAO != null) ? usuarioDAO : new UsuarioDAO();
    }

    public List<Usuario> listarTodos() throws SQLException {
        return usuarioDAO.listarTodos();
    }

    public Usuario crearUsuario(Usuario usuario) throws SQLException {
        if (usuario == null) {
            throw new IllegalArgumentException("Datos de usuario inválidos.");
        }
        if (usuario.getNombreUsuario() == null || usuario.getNombreUsuario().trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de usuario es obligatorio.");
        }
        if (usuario.getNombre() == null || usuario.getNombre().trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre es obligatorio.");
        }
        if (usuario.getApellido() == null || usuario.getApellido().trim().isEmpty()) {
            throw new IllegalArgumentException("El apellido es obligatorio.");
        }
        if (!SOLO_LETRAS.matcher(usuario.getNombre().trim()).matches()) {
            throw new IllegalArgumentException("El nombre solo puede contener letras.");
        }
        if (!SOLO_LETRAS.matcher(usuario.getApellido().trim()).matches()) {
            throw new IllegalArgumentException("El apellido solo puede contener letras.");
        }
        if (usuario.getContrasena() == null || usuario.getContrasena().trim().length() < 4) {
            throw new IllegalArgumentException("La contraseña debe tener al menos 4 caracteres.");
        }
        if (usuario.getRol() == null) {
            throw new IllegalArgumentException("Debe seleccionar un rol válido (ADMIN, GERENTE o EMPLEADO).");
        }

        String usernameLimpio = usuario.getNombreUsuario().trim().toLowerCase();
        if (usuarioDAO.existeNombreUsuario(usernameLimpio, 0)) {
            throw new IllegalArgumentException("El nombre de usuario '" + usernameLimpio + "' ya está en uso.");
        }

        usuario.setNombreUsuario(usernameLimpio);
        usuario.setNombre(usuario.getNombre().trim());
        usuario.setApellido(usuario.getApellido().trim());
        usuario.setContrasena(hashearSiCorresponde(usuario.getContrasena().trim()));

        return usuarioDAO.crear(usuario);
    }

    public void actualizarUsuario(Usuario usuario, int idOperador) throws SQLException {
        if (usuario == null || usuario.getId() <= 0) {
            throw new IllegalArgumentException("ID de usuario inválido.");
        }
        Usuario existente = usuarioDAO.buscarPorId(usuario.getId());
        if (existente == null) {
            throw new IllegalArgumentException("El usuario no existe.");
        }
        if (usuario.getNombre() == null || usuario.getNombre().trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre es obligatorio.");
        }
        if (usuario.getApellido() == null || usuario.getApellido().trim().isEmpty()) {
            throw new IllegalArgumentException("El apellido es obligatorio.");
        }
        if (!SOLO_LETRAS.matcher(usuario.getNombre().trim()).matches()) {
            throw new IllegalArgumentException("El nombre solo puede contener letras.");
        }
        if (!SOLO_LETRAS.matcher(usuario.getApellido().trim()).matches()) {
            throw new IllegalArgumentException("El apellido solo puede contener letras.");
        }
        if (usuario.getRol() == null) {
            throw new IllegalArgumentException("Debe seleccionar un rol válido (ADMIN, GERENTE o EMPLEADO).");
        }
        if (usuario.getContrasena() != null && !usuario.getContrasena().trim().isEmpty()
                && usuario.getContrasena().trim().length() < 4) {
            throw new IllegalArgumentException("La nueva contraseña debe tener al menos 4 caracteres.");
        }

        // Evitar que el operador se desactive o se quite su propio rol crítico
        if (usuario.getId() == idOperador) {
            if (!usuario.isActivo()) {
                throw new IllegalArgumentException("No puedes desactivar tu propio usuario.");
            }
            if (existente.getRol() == Rol.ADMIN && usuario.getRol() != Rol.ADMIN) {
                throw new IllegalArgumentException("No puedes quitarte tu propio rol de ADMIN.");
            }
            if (existente.getRol() == Rol.GERENTE && usuario.getRol() != Rol.GERENTE) {
                throw new IllegalArgumentException("No puedes cambiar tu propio rol de GERENTE.");
            }
        }

        // Evitar dejar el sistema sin ningún ADMIN o GERENTE activo
        if (existente.getRol() == Rol.ADMIN && existente.isActivo()
                && (usuario.getRol() != Rol.ADMIN || !usuario.isActivo())) {
            if (contarActivosPorRol(Rol.ADMIN) <= 1) {
                throw new IllegalArgumentException("Debe existir al menos un usuario ADMIN activo en el sistema.");
            }
        }
        if (existente.getRol() == Rol.GERENTE && existente.isActivo()
                && (usuario.getRol() != Rol.GERENTE || !usuario.isActivo())) {
            if (contarActivosPorRol(Rol.GERENTE) <= 1) {
                throw new IllegalArgumentException("Debe existir al menos un usuario GERENTE activo en el sistema.");
            }
        }

        usuario.setNombre(usuario.getNombre().trim());
        usuario.setApellido(usuario.getApellido().trim());
        if (usuario.getContrasena() != null && !usuario.getContrasena().trim().isEmpty()) {
            usuario.setContrasena(hashearSiCorresponde(usuario.getContrasena().trim()));
        } else {
            usuario.setContrasena(existente.getContrasena());
        }

        usuarioDAO.actualizar(usuario);
    }

    public void cambiarEstadoUsuario(int idObjetivo, boolean activo, int idOperador) throws SQLException {
        Usuario existente = usuarioDAO.buscarPorId(idObjetivo);
        if (existente == null) {
            throw new IllegalArgumentException("El usuario no existe.");
        }
        if (!activo && idObjetivo == idOperador) {
            throw new IllegalArgumentException("No puedes dar de baja tu propio usuario.");
        }
        if (!activo && existente.getRol() == Rol.ADMIN && existente.isActivo()) {
            if (contarActivosPorRol(Rol.ADMIN) <= 1) {
                throw new IllegalArgumentException("No se puede dar de baja al único ADMIN activo del sistema.");
            }
        }
        if (!activo && existente.getRol() == Rol.GERENTE && existente.isActivo()) {
            if (contarActivosPorRol(Rol.GERENTE) <= 1) {
                throw new IllegalArgumentException("No se puede dar de baja al único GERENTE activo del sistema.");
            }
        }
        usuarioDAO.cambiarEstado(idObjetivo, activo);
    }

    public void cambiarContrasenaPropia(int idUsuario, String contrasenaActual, String contrasenaNueva) throws SQLException {
        if (idUsuario <= 0) {
            throw new IllegalArgumentException("Sesión de usuario no válida.");
        }
        if (contrasenaActual == null || contrasenaActual.trim().isEmpty()) {
            throw new IllegalArgumentException("Debe ingresar su contraseña actual.");
        }
        if (contrasenaNueva == null || contrasenaNueva.trim().length() < 4) {
            throw new IllegalArgumentException("La nueva contraseña debe tener al menos 4 caracteres.");
        }
        if (contrasenaActual.equals(contrasenaNueva)) {
            throw new IllegalArgumentException("La nueva contraseña debe ser diferente a la actual.");
        }

        Usuario usuario = usuarioDAO.buscarPorId(idUsuario);
        if (usuario == null || !usuario.isActivo()) {
            throw new IllegalArgumentException("Usuario no válido o inactivo.");
        }
        if (!usuario.validarContrasena(contrasenaActual)) {
            throw new IllegalArgumentException("La contraseña actual ingresada es incorrecta.");
        }

        String nuevaHasheada = hashearSiCorresponde(contrasenaNueva.trim());
        boolean actualizada = usuarioDAO.cambiarContrasena(idUsuario, nuevaHasheada);
        if (!actualizada) {
            throw new IllegalArgumentException("No se pudo actualizar la contraseña.");
        }
    }

    private int contarActivosPorRol(Rol rol) throws SQLException {
        int total = 0;
        for (Usuario u : usuarioDAO.listarTodos()) {
            if (u != null && u.isActivo() && u.getRol() == rol) {
                total++;
            }
        }
        return total;
    }

    private String hashearSiCorresponde(String clave) {
        if (clave == null) return null;
        if (clave.startsWith("$2a$") || clave.startsWith("$2b$") || clave.startsWith("$2y$")) {
            return clave;
        }
        try {
            Class<?> bcryptClass = Class.forName("org.mindrot.jbcrypt.BCrypt");
            var gensalt = bcryptClass.getMethod("gensalt");
            var hashpw = bcryptClass.getMethod("hashpw", String.class, String.class);
            Object salt = gensalt.invoke(null);
            return (String) hashpw.invoke(null, clave, salt);
        } catch (ReflectiveOperationException e) {
            // Si aún no agregaste jBCrypt al pom.xml, devuelve la clave sin romper compilación
            return clave;
        }
    }
}
