/**
 * DIETÉTICA VIDA NATURAL — CONTROL DE STOCK MÍNIMO (V1)
 */

document.addEventListener("DOMContentLoaded", () => {
    if (!inicializarLayout("stock-bajo")) return;
    cargarStockBajo();
});

function formatearStock(valor) {
    return Number(Number(valor || 0).toFixed(3));
}

async function cargarStockBajo() {
    try {
        const endpoint = (usuarioActual && usuarioActual.rol === "EMPLEADO")
            ? "/api/productos/stock-critico"
            : "/api/productos/stock-bajo";
        const res = await fetch(endpoint);
        const productos = await res.json();
        const tbody = document.getElementById("tbody-stock-bajo");
        tbody.innerHTML = "";

        if (!productos || productos.length === 0) {
            tbody.innerHTML = `<tr><td colspan="7" class="text-center" style="padding:1.8rem; color:var(--text-secondary);">
                No se registran productos con existencias por debajo del límite de stock mínimo.
            </td></tr>`;
            return;
        }

        productos.forEach(p => {
            const diferencia = formatearStock(p.stockMinimo - p.stockActual);
            const tr = document.createElement("tr");
            tr.innerHTML = `
                <td><code>${p.codigo}</code></td>
                <td>${p.descripcion}</td>
                <td><span class="badge">${p.categoria}</span></td>
                <td><strong class="text-danger">${formatearStock(p.stockActual)}</strong></td>
                <td>${formatearStock(p.stockMinimo)}</td>
                <td>${diferencia > 0 ? '+' + diferencia + ' faltantes' : 'Stock agotado'}</td>
                <td><span class="badge badge-danger">Reponer</span></td>
            `;
            tbody.appendChild(tr);
        });
    } catch (err) {
        console.error("Error al cargar stock crítico:", err);
    }
}
