package com.vidanatural.service;

import java.util.List;
import java.util.regex.Pattern;

import com.vidanatural.dao.ClienteDAO;
import com.vidanatural.model.Cliente;

public class GestorClientes {
    private static final Pattern SOLO_LETRAS = Pattern.compile("^[\\p{L} ]+$");
    private static final Pattern DNI = Pattern.compile("^[0-9]{8}$");
    private static final Pattern TELEFONO = Pattern.compile("^[0-9]{10}$");
    private static final Pattern EMAIL_GMAIL = Pattern.compile("^[A-Za-z0-9._]+@gmail\\.com$", Pattern.CASE_INSENSITIVE);

    private final ClienteDAO clienteDAO = new ClienteDAO();

    public List<Cliente> listar(boolean soloActivos) {
        return clienteDAO.listarTodos(soloActivos);
    }

    public List<Cliente> buscar(String termino) {
        if (termino == null || termino.isBlank()) {
            return clienteDAO.listarTodos(true);
        }
        return clienteDAO.buscar(termino);
    }

    public Cliente buscarPorId(int id) {
        return clienteDAO.buscarPorId(id);
    }

    public Cliente registrar(Cliente cliente) throws Exception {
        validar(cliente);
        clienteDAO.crear(cliente);
        return cliente;
    }

    public boolean actualizar(Cliente cliente) throws Exception {
        if (cliente.getId() <= 0) {
            throw new Exception("ID de cliente inválido.");
        }
        validar(cliente);
        return clienteDAO.actualizar(cliente);
    }

    public boolean cambiarEstado(int id, boolean activo) throws Exception {
        if (id <= 0) {
            throw new Exception("ID de cliente inválido.");
        }
        return clienteDAO.cambiarEstado(id, activo);
    }

    private void validar(Cliente c) throws Exception {
        if (c == null) throw new Exception("Datos de cliente requeridos.");
        if (c.getNombre() == null || c.getNombre().isBlank()) {
            throw new Exception("El nombre del cliente es obligatorio.");
        }
        if (c.getApellido() == null || c.getApellido().isBlank()) {
            throw new Exception("El apellido del cliente es obligatorio.");
        }
        if (!SOLO_LETRAS.matcher(c.getNombre().trim()).matches()) {
            throw new Exception("El nombre solo puede contener letras.");
        }
        if (!SOLO_LETRAS.matcher(c.getApellido().trim()).matches()) {
            throw new Exception("El apellido solo puede contener letras.");
        }
        if (c.getDniCuit() != null && !c.getDniCuit().isBlank() && !DNI.matcher(c.getDniCuit().trim()).matches()) {
            throw new Exception("El DNI debe tener exactamente 8 números.");
        }
        if (c.getTelefono() != null && !c.getTelefono().isBlank() && !TELEFONO.matcher(c.getTelefono().trim()).matches()) {
            throw new Exception("El teléfono debe tener exactamente 10 números.");
        }
        if (c.getEmail() != null && !c.getEmail().isBlank() && !EMAIL_GMAIL.matcher(c.getEmail().trim()).matches()) {
            throw new Exception("El correo debe terminar en @gmail.com.");
        }
    }
}
