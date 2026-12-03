# M3 — Conductores y Vehículos

## Iniciar la aplicación

1. Abrí Docker y dejalo funcionando. Necesitás tener Git instalado e Internet para la primera ejecución.
2. Abrí una terminal en esta carpeta y ejecutá:

   ```bash
   bash scripts/defensa.sh iniciar
   ```

3. Cuando termine, abrí [http://localhost:3003](http://localhost:3003) y elegí **Ingresar M3**.

La primera vez puede tardar: se descargan y preparan los componentes. El comando inicia M1, M3 y M4.

Para probar como conductor, usá el usuario `m3-driver` y la contraseña `m3-driver-123`. Para ingresar como operador, usá `m3-operator` y `m3-operator-local`.

M4 está en [http://localhost:8040](http://localhost:8040).

## Detener la aplicación

```bash
bash scripts/defensa.sh parar
```

Para más detalles, consultá el [README completo](README_DETALLADO.md).
