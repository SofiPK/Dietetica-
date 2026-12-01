package com.vidanatural.model;

import com.vidanatural.security.Rol;

public class Usuario {
    private int id;
    private String nombreUsuario;
    private String nombre;
    private String apellido;
    private String contrasena;
    private Rol rol;
    private boolean activo = true;

    public Usuario() {}

    public Usuario(int id, String nombreUsuario, String nombre, String apellido, String contrasena, Rol rol) {
        this(id, nombreUsuario, nombre, apellido, contrasena, rol, true);
    }

    public Usuario(int id, String nombreUsuario, String nombre, String apellido, String contrasena, Rol rol, boolean activo) {
        this.id = id;
        this.nombreUsuario = nombreUsuario;
        this.nombre = nombre;
        this.apellido = apellido;
        this.contrasena = contrasena;
        this.rol = rol;
        this.activo = activo;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getNombreUsuario() { return nombreUsuario; }
    public void setNombreUsuario(String nombreUsuario) { this.nombreUsuario = nombreUsuario; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellido() { return apellido; }
    public void setApellido(String apellido) { this.apellido = apellido; }

    public String getContrasena() { return contrasena; }
    public void setContrasena(String contrasena) { this.contrasena = contrasena; }

    public Rol getRol() { return rol; }
    public void setRol(Rol rol) { this.rol = rol; }

    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public boolean tieneRol(Rol... rolesPermitidos) {
        if (!this.activo || this.rol == null || rolesPermitidos == null) {
            return false;
        }
        for (Rol permitido : rolesPermitidos) {
            if (this.rol == permitido) {
                return true;
            }
        }
        return false;
    }

    public boolean validarContrasena(String pass) {
        if (pass == null || this.contrasena == null || this.contrasena.isBlank()) {
            return false;
        }
        if (this.contrasena.startsWith("$2a$") || this.contrasena.startsWith("$2b$") || this.contrasena.startsWith("$2y$")) {
            try {
                Class<?> bcryptClass = Class.forName("org.mindrot.jbcrypt.BCrypt");
                var method = bcryptClass.getMethod("checkpw", String.class, String.class);
                Object res = method.invoke(null, pass, this.contrasena);
                return Boolean.TRUE.equals(res);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Falta dependencia jBCrypt en el classpath para validar hashes BCrypt", e);
            }
        }
        return this.contrasena.equals(pass);
    }
}
