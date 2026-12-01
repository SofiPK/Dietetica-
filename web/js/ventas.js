/**
 * DIETÉTICA VIDA NATURAL — MÓDULO DE REGISTRAR VENTA (V1)
 */

var carritoActual = [];
var productoSeleccionadoParaVenta = null;
var listaProductosGlobal = [];

document.addEventListener("DOMContentLoaded", () => {
    if (!inicializarLayout("ventas")) return;
    cargarDatalistProductosVenta();
    cargarSelectorClientesVenta();
});

function formatearCantidad(valor) {
    return Number(Number(valor || 0).toFixed(3));
}

async function cargarSelectorClientesVenta() {
    try {
        const res = await fetch("/api/clientes?soloActivos=true");
        const clientes = await res.json();
        const select = document.getElementById("venta-cliente");
        if (!select) return;

        select.innerHTML = `<option value="">Consumidor Final (Sin asignar)</option>`;
        clientes.forEach(c => {
            const opt = document.createElement("option");
            opt.value = c.id;
            opt.textContent = `${c.nombre} ${c.apellido}${c.dniCuit ? ` (DNI: ${c.dniCuit})` : ""}`;
            select.appendChild(opt);
        });
    } catch (err) {
        console.error("Error al cargar clientes en venta:", err);
    }
}

async function cargarDatalistProductosVenta() {
    try {
        const res = await fetch("/api/productos");
        listaProductosGlobal = await res.json();
        const datalist = document.getElementById("datalist-productos-venta");
        if (!datalist) return;

        datalist.innerHTML = "";
        listaProductosGlobal
            .filter(p => p.activo)
            .forEach(p => {
                const option = document.createElement("option");
                option.value = p.codigo;
                option.textContent = `${p.descripcion} — $${p.precioUnitario.toFixed(2)} (Stock: ${formatearCantidad(p.stockActual)})`;
                datalist.appendChild(option);
            });
    } catch (err) {
        console.error("Error al cargar sugerencias de productos:", err);
    }
}

function seleccionarDesdeDatalistVenta() {
    limpiarSeleccionProductoVenta();
    const valor = document.getElementById("venta-codigo").value.trim().toUpperCase();
    const coincidenciaExacta = listaProductosGlobal.find(p => p.activo && p.codigo.toUpperCase() === valor);
    if (coincidenciaExacta) {
        buscarProductoParaVenta(true);
    }
}

function limpiarSeleccionProductoVenta() {
    productoSeleccionadoParaVenta = null;
    document.getElementById("venta-info-prod").style.display = "none";
}

async function buscarProductoParaVenta(silencioso = false) {
    const entrada = document.getElementById("venta-codigo").value.trim();
    const alerta = document.getElementById("venta-alerta");
    const infoBox = document.getElementById("venta-info-prod");

    alerta.style.display = "none";
    infoBox.style.display = "none";
    productoSeleccionadoParaVenta = null;

    if (!entrada) {
        mostrarAlertaVenta("Ingrese un código o nombre de producto.", "error");
        return null;
    }

    let codigoBuscar = entrada.toUpperCase();
    const porNombre = listaProductosGlobal.find(
        p => p.activo && p.descripcion.toLowerCase().includes(entrada.toLowerCase())
    );
    if (!listaProductosGlobal.some(p => p.codigo.toUpperCase() === codigoBuscar) && porNombre) {
        codigoBuscar = porNombre.codigo;
        document.getElementById("venta-codigo").value = codigoBuscar;
    }

    try {
        const res = await fetch(`/api/productos/buscar?codigo=${encodeURIComponent(codigoBuscar)}`);
        if (!res.ok) {
            mostrarAlertaVenta(`Producto '${entrada}' no encontrado o código inexistente.`, "error");
            return null;
        }

        const prod = await res.json();
        if (!prod || !prod.activo) {
            mostrarAlertaVenta("El producto se encuentra dado de baja en el sistema.", "error");
            return null;
        }

        productoSeleccionadoParaVenta = prod;

        document.getElementById("vip-desc").textContent = `${prod.codigo} - ${prod.descripcion}`;
        document.getElementById("vip-cat").textContent = prod.categoria;
        document.getElementById("vip-precio").textContent = prod.precioUnitario.toFixed(2);

        const stockBadge = document.getElementById("vip-stock");
        stockBadge.textContent = `${formatearCantidad(prod.stockActual)}`;
        stockBadge.className = `badge ${prod.stockActual >= prod.stockMinimo ? 'badge-success' : 'badge-danger'}`;

        infoBox.style.display = "block";
        if (!silencioso) {
            document.getElementById("venta-cantidad").focus();
        }
        return prod;

    } catch (err) {
        mostrarAlertaVenta("Error de conexión al buscar el producto.", "error");
        return null;
    }
}

async function agregarItemVenta() {
    const alerta = document.getElementById("venta-alerta");
    alerta.style.display = "none";

    let prod = productoSeleccionadoParaVenta;
    const codigoInput = document.getElementById("venta-codigo").value.trim().toUpperCase();

    if (!prod || prod.codigo.toUpperCase() !== codigoInput) {
        prod = await buscarProductoParaVenta(true);
        if (!prod) return;
    }

    const cantidad = formatearCantidad(parseFloat(document.getElementById("venta-cantidad").value));
    if (isNaN(cantidad) || cantidad <= 0) {
        mostrarAlertaVenta("Ingrese una cantidad válida mayor a cero.", "error");
        return;
    }

    const cantidadEnCarrito = carritoActual
        .filter(item => item.codigo === prod.codigo)
        .reduce((sum, item) => sum + item.cantidad, 0);

    if (formatearCantidad(cantidadEnCarrito + cantidad) > prod.stockActual) {
        mostrarAlertaVenta(
            `Stock insuficiente para '${prod.descripcion}'. Disponible: ${formatearCantidad(prod.stockActual)} (En carrito: ${formatearCantidad(cantidadEnCarrito)}).`,
            "error"
        );
        return;
    }

    const existente = carritoActual.find(item => item.codigo === prod.codigo);
    if (existente) {
        existente.cantidad = formatearCantidad(existente.cantidad + cantidad);
        existente.subtotal = Math.round(existente.cantidad * prod.precioUnitario * 100) / 100;
    } else {
        carritoActual.push({
            codigo: prod.codigo,
            descripcion: prod.descripcion,
            precioUnitario: prod.precioUnitario,
            cantidad: cantidad,
            subtotal: Math.round(cantidad * prod.precioUnitario * 100) / 100
        });
    }

    renderizarCarrito();

    document.getElementById("venta-codigo").value = "";
    document.getElementById("venta-cantidad").value = "1";
    document.getElementById("venta-info-prod").style.display = "none";
    productoSeleccionadoParaVenta = null;
    document.getElementById("venta-codigo").focus();
}

function renderizarCarrito() {
    const tbody = document.getElementById("tbody-carrito");
    tbody.innerHTML = "";

    if (carritoActual.length === 0) {
        tbody.innerHTML = `<tr class="empty-row"><td colspan="6">No hay productos agregados a la venta.</td></tr>`;
        document.getElementById("venta-total").textContent = "$0.00";
        return;
    }

    let total = 0;
    carritoActual.forEach((item, index) => {
        total += item.subtotal;
        const tr = document.createElement("tr");
        tr.innerHTML = `
            <td><code>${item.codigo}</code></td>
            <td>${item.descripcion}</td>
            <td>$${item.precioUnitario.toFixed(2)}</td>
            <td>${formatearCantidad(item.cantidad)}</td>
            <td><strong>$${item.subtotal.toFixed(2)}</strong></td>
            <td>
                <button class="btn btn-outline-danger btn-sm" onclick="quitarItemCarrito(${index})">Quitar</button>
            </td>
        `;
        tbody.appendChild(tr);
    });

    document.getElementById("venta-total").textContent = `$${total.toFixed(2)}`;
}

function quitarItemCarrito(index) {
    carritoActual.splice(index, 1);
    renderizarCarrito();
}

async function confirmarVentaFinal() {
    if (carritoActual.length === 0) {
        mostrarAlertaVenta("Debe incorporar al menos un producto a la venta.", "error");
        return;
    }

    const clienteSelect = document.getElementById("venta-cliente");
    const clienteVal = clienteSelect.value;
    const clienteTexto = clienteVal ? clienteSelect.options[clienteSelect.selectedIndex].text : "Consumidor Final";
    const medioPago = document.getElementById("venta-medio-pago").value;

    const itemsSnapshot = carritoActual.map(item => ({ ...item }));

    const payload = {
        clienteId: clienteVal ? parseInt(clienteVal, 10) : null,
        medioPago: medioPago,
        detalles: carritoActual.map(item => ({
            productoCodigo: item.codigo,
            cantidad: item.cantidad,
            subtotal: item.subtotal
        }))
    };

    try {
        const res = await fetch("/api/ventas", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        });

        const data = await res.json();
        if (res.ok && data.exito) {
            const totalCobrado = data.importeTotal !== undefined ? data.importeTotal : itemsSnapshot.reduce((s, i) => s + i.subtotal, 0);

            const ventaParaRemito = {
                id: data.ventaId || "-",
                fecha: new Date().toISOString(),
                clienteNombre: clienteTexto,
                medioPago: medioPago,
                importeTotal: totalCobrado,
                estado: "CONFIRMADA",
                operador: `${usuarioActual.nombre} ${usuarioActual.apellido}`,
                detalles: itemsSnapshot.map(i => ({
                    productoCodigo: i.codigo,
                    descripcion: i.descripcion,
                    cantidad: i.cantidad,
                    precioUnitario: i.precioUnitario,
                    subtotal: i.subtotal
                }))
            };

            carritoActual = [];
            renderizarCarrito();
            document.getElementById("venta-cliente").value = "";
            document.getElementById("venta-info-prod").style.display = "none";
            document.getElementById("venta-alerta").style.display = "none";
            cargarDatalistProductosVenta();

            abrirModalRemitoDesdeObjeto(ventaParaRemito);
        } else {
            mostrarAlertaVenta(data.error || "No se pudo registrar la venta.", "error");
        }
    } catch (err) {
        mostrarAlertaVenta("Error de conexión al registrar la venta.", "error");
    }
}

function mostrarAlertaVenta(mensaje, tipo) {
    const alerta = document.getElementById("venta-alerta");
    alerta.textContent = mensaje;
    alerta.className = `alert alert-${tipo}`;
    alerta.style.display = "block";
}

function abrirModalRemitoDesdeObjeto(venta) {
    const fechaFmt = venta.fecha ? venta.fecha.replace("T", " ").substring(0, 19) : "-";
    document.getElementById("remito-numero").textContent = `#${venta.id}`;
    document.getElementById("remito-fecha").textContent = fechaFmt;
    document.getElementById("remito-cliente").textContent = venta.clienteNombre || "Consumidor Final";
    document.getElementById("remito-medio-pago").textContent = venta.medioPago || "EFECTIVO";
    document.getElementById("remito-estado").textContent = venta.estado || "CONFIRMADA";
    document.getElementById("remito-operador").textContent = venta.operador || (usuarioActual ? `${usuarioActual.nombre} ${usuarioActual.apellido}` : "-");

    const tbody = document.getElementById("remito-tbody-items");
    tbody.innerHTML = "";
    (venta.detalles || []).forEach(d => {
        const precioUnit = d.precioUnitario !== undefined
            ? d.precioUnitario
            : (d.cantidad > 0 ? d.subtotal / d.cantidad : 0);

        const tr = document.createElement("tr");
        tr.innerHTML = `
            <td><code>${d.productoCodigo}</code></td>
            <td>${d.descripcion || "-"}</td>
            <td>${formatearCantidad(d.cantidad)}</td>
            <td>$${precioUnit.toFixed(2)}</td>
            <td><strong>$${(d.subtotal || 0).toFixed(2)}</strong></td>
        `;
        tbody.appendChild(tr);
    });

    document.getElementById("remito-total").textContent = `$${(venta.importeTotal || 0).toFixed(2)}`;
    document.getElementById("modal-remito").style.display = "flex";
}

function cerrarModalRemito() {
    document.getElementById("modal-remito").style.display = "none";
}

function imprimirRemito() {
    window.print();
}
