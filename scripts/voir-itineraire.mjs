// Usage : node scripts/voir-itineraire.mjs [pharmacieId] [lat] [lon] [http://localhost:8082]
// Demande l'itinéraire au backend puis l'affiche sur une carte OpenStreetMap dans le navigateur.
// La page est servie sur http://localhost:8765 (et non ouverte comme fichier) : les serveurs de tuiles
// d'OpenStreetMap refusent les pages sans origine (file://). Ctrl+C pour arrêter.
import { createServer } from 'node:http';
import { exec } from 'node:child_process';

const [id = '4', lat = '3.87', lon = '11.52', base = 'http://localhost:8082'] = process.argv.slice(2);

const rep = await fetch(`${base}/api/pharmacies/${id}/itineraire?lat=${lat}&lon=${lon}`);
const itin = await rep.json();
if (!rep.ok) {
  console.error(`Erreur ${rep.status} : ${itin.message ?? JSON.stringify(itin)}`);
  process.exit(1);
}
const ph = await (await fetch(`${base}/api/pharmacies/${id}`)).json().catch(() => ({}));
const nom = ph?.data?.name ?? ph?.name ?? ph?.nom ?? `Pharmacie ${id}`;

const resume = itin.source === 'ors'
  ? `${itin.distanceKm} km · ${itin.durationMin} min en voiture (OpenRouteService)`
  : 'Mode de secours : ligne droite (service d\'itinéraire indisponible)';
console.log(`${nom} — ${resume}`);

const html = `<!DOCTYPE html>
<html lang="fr"><head><meta charset="utf-8"><title>Itinéraire — ${nom}</title>
<meta name="viewport" content="width=device-width, initial-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<style>html,body,#carte{height:100%;margin:0}#info{position:absolute;top:10px;left:50px;z-index:1000;background:#fff;
padding:8px 12px;border-radius:8px;font:15px system-ui;box-shadow:0 1px 4px #0004}</style></head>
<body><div id="info"><b>${nom}</b><br>${resume}</div><div id="carte"></div>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<script>
const points = ${JSON.stringify(itin.geometry)};
const carte = L.map('carte');
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { attribution: '© OpenStreetMap', maxZoom: 19 }).addTo(carte);
const trace = L.polyline(points, { color: '${itin.source === 'ors' ? '#0a7d4f' : '#c0392b'}', weight: 5,
  dashArray: ${itin.source === 'ors' ? 'null' : "'8 8'"} }).addTo(carte);
L.marker(points[0]).addTo(carte).bindPopup('Départ');
L.marker(points[points.length - 1]).addTo(carte).bindPopup(${JSON.stringify(nom)}).openPopup();
carte.fitBounds(trace.getBounds(), { padding: [40, 40] });
</script></body></html>`;

const PORT = 8765;
createServer((req, res) => {
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(html);
}).listen(PORT, '127.0.0.1', () => {
  console.log(`Carte : http://localhost:${PORT}  (Ctrl+C pour arrêter)`);
  exec(`start "" "http://localhost:${PORT}"`);
});
