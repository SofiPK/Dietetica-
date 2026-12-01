/**
 * DIETÉTICA VIDA NATURAL — CONFIGURACIÓN DE API Y SESIÓN (V1)
 * La autenticación y los roles se validan en el servidor mediante la cookie HttpOnly VN_SESSION_ID.
 */

let usuarioActual = null;

function obtenerUsuarioSesion() {
    const sesion = localStorage.getItem("vida_natural_user");
    if (!sesion) return null;
    try {
        usuarioActual = JSON.parse(sesion);
        return usuarioActual;
    } catch (e) {
        localStorage.removeItem("vida_natural_user");
        return null;
    }
}

const fetchOriginal = window.fetch;
window.fetch = async function(url, options = {}) {
    if (typeof url === "string" && url.startsWith("/api/")) {
        options.credentials = options.credentials || "same-origin";
    }
    const res = await fetchOriginal(url, options);
    if (typeof url === "string" && url.startsWith("/api/") && url !== "/api/login" && url !== "/api/logout" && res.status === 401) {
        localStorage.removeItem("vida_natural_user");
        usuarioActual = null;
        const enPages = window.location.pathname.includes("/pages/");
        window.location.href = enPages ? "../index.html" : "index.html";
    }
    return res;
};
