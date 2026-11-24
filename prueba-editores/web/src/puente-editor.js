// API común que usa la app Android para hablar con cada editor web.
// window.editor = { cargar(texto, lenguajeId), insertar(texto), tab(),
//                   mover(direccion), deshacer(), texto() }
export function instalar(api) {
  window.editor = api;
  if (window.Android && typeof window.Android.listo === "function") {
    window.Android.listo();
  }
}
