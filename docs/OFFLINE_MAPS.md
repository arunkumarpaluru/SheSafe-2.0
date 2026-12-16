# SheSafe offline map packages

SheSafe can render a saved location history over a user-imported raster MBTiles package. The app does not download map tiles or contact public tile servers.

## Supported package

- SQLite MBTiles database with metadata and tiles tables.
- Raster format: png, jpg, jpeg or webp. Vector PBF tiles are not supported.
- Required non-empty attribution metadata; the app displays it with the map.
- Scheme: tms (default) or xyz.
- minzoom and maxzoom metadata in the range 0–22.
- Maximum imported file size: 200 MB. Individual raster tiles must decode to no more than 512 × 512 pixels.

## Use

1. Obtain an MBTiles package from a provider whose licence explicitly permits offline storage and use. Preserve its attribution and any additional licence notices.
2. Start a location session and record at least one valid GPS point.
3. Open the saved route section and choose **Import licensed MBTiles package**.
4. Select the .mbtiles file in Android's document picker. SheSafe validates its schema, raster format, tile count, zoom metadata and attribution before replacing the previous package.
5. The map displays a 3 × 3 tile window around the latest saved point at zoom 15, clamped to the package's zoom range. A saved route overlay is drawn when the route points fit in the displayed window.
6. Use **Delete offline map package** to remove the imported map. The app's **Delete all local safety data** action also removes the package and any interrupted import file.

## Limitations

- No automatic map downloads, tile scraping, geocoding, nearby-service discovery, offline route calculation or turn-by-turn navigation.
- A missing tile means the package does not contain that location/zoom; it is not evidence that a road or service is absent.
- The route overlay is a GPS track, not a road-matched route.
- The user is responsible for selecting lawful map data and observing its attribution/licence conditions.
- Exported GPX files are saved to the user-selected destination and are outside the app's local-data deletion boundary.
