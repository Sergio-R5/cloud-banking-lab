# Guion de defensa por rol

Propuesta de diez minutos **incluyendo la demo**, más cinco de preguntas, sujeta al tiempo que confirme el profesor. El archivo conserva 37 diapositivas como material de apoyo: seleccionar las indicadas y abrir las demás para ampliar o responder preguntas. No recorrer las 37 durante diez minutos.

| Tiempo | Expone | Diapositivas de apoyo | Mensaje y evidencia |
|---|---|---|---|
| 0:00–1:00 | Ulises Estepa, PM | 1–5; priorizar 3 y 4 | Equipo, problema y valor. Una respuesta perdida puede dejar una transferencia incierta. Proponemos comprobar su resultado y recuperar sin duplicar dinero. |
| 1:00–2:30 | Maximiliano Rubio, Backend | 6–14; priorizar 7, 8 y 12 | Java/Python según condiciones, responsabilidades del gateway y una decisión de la Saga. Java se elige por contratos tipados, fronteras transaccionales y resiliencia integrada para la Saga. |
| 2:30–3:30 | Martín Vera, DB | 15–21; priorizar 16 y 21 | Justificar PostgreSQL con restricciones, bloqueos e integridad relacional; separar transacciones locales de Saga. Explicar restauración. Separar miles de registros en CI de la prueba AWS de 112 transferencias. |
| 3:30–5:00 | Sergio Rubio, Cloud Security | 22–28; priorizar 22 y 27 | HTTPS, IAM y SQS; carga breve con 48 clientes. Presupuesto de A: 30,51 USD (20,51 directo + 10 de provisión); tabla de cinco configuraciones con supuestos. C: 132,63; D: 221,64; E: 165,78. El margen del 20% se muestra aparte. |
| 5:00–9:00 | Ulises opera; Maximiliano y Martín explican | 29 y navegador /demo/ | Crear dos cuentas, transferir, rechazar por fondos, repetir/conflicto de clave, concurrencia y falla/recuperación. Si se reduce el tiempo, mantener éxito, idempotencia y concurrencia y usar evidencia para los demás casos. |
| 9:00–10:00 | Ulises, con Sergio si corresponde | 30–31 | Límites: sin autenticación de clientes, instancia única, débito tardío residual, RTO completo pendiente y validación de la nueva interfaz en AWS por realizar. |
| Preguntas | Responde el dueño del tema | 32–37 y material de apoyo | Resultados, código y fuentes. El anexo respalda la demo en vivo. |

## Apertura sugerida, unos 60 segundos

Somos el Equipo Alan Turing. Una transferencia puede descontar dinero y perder la respuesta antes de confirmar el abono. Repetirla sin control puede duplicar movimientos y dificulta explicar qué ocurrió. Nuestra prueba de concepto muestra cómo coordinar esas operaciones, conservar su historial y recuperarlas o compensarlas ante fallas. La ejecutamos en AWS y la evaluamos con transferencias concurrentes, solicitudes repetidas y recuperación de datos. El valor para un equipo bancario es poder ensayar decisiones de integridad y resiliencia con evidencia verificable antes de evolucionar la solución. Hoy es un laboratorio con fondos ficticios: autenticación de clientes y alta disponibilidad requieren una siguiente etapa. En la demostración mostraremos qué sucede cuando una transferencia funciona y cuando algo falla.

## Preparación por integrante

- **Ulises:** seleccionar diapositivas, operar la interfaz y registrar tres checkpoints reales con fecha, participantes, acuerdos y evidencias. Registrar los dos ensayos y el video cuando efectivamente se realicen. El material preparado no demuestra que una reunión ocurrió.
- **Maximiliano:** defender Java con DTO tipados, transacciones Spring y circuitos separados; con una vCPU midió ~17% más débitos y ~25% más lecturas. Explicar gateway, estados finales/en curso, hasta tres intentos totales e idempotencia. El benchmark cubre cuentas, no dos plataformas completas ni cold starts Lambda. Python también tiene Decimal.
- **Martín:** defender PostgreSQL 16 por NUMERIC, CHECK/UNIQUE/FK, bloqueos y outbox transaccional; comparar MySQL viable y DynamoDB como rediseño. Explicar un débito por operación y conservación final del dinero. Restaurar un respaldo no mide el RTO completo. El RPO de 24 h depende del respaldo diario exitoso.
- **Sergio:** explicar CIDR y salida por Internet Gateway sin NAT en el diseño actual, IAM, HTTPS y el modelo de cinco presupuestos. La provisión de 10 USD es una asignación, no una tarifa; A/B no tienen la redundancia de C–E. C/D usan salida pública restringida y E presupuesta dos NAT. Reproducir `python scripts/estimar-costos.py --verificar` si se pide el cálculo. T3.medium aumenta RAM, no cantidad de vCPU ni línea base. Dos EC2 no eliminan una base Single-AZ; Fargate requiere réplicas. Budget de 10 USD es alerta, no gasto ni tope.

## Operación de la demo

Seguir [DEMO_WEB.md](../../DEMO_WEB.md). Usar datos nuevos y un único operador. Ingresar el token fuera de proyección, no grabarlo y restaurar el modo normal después de probar fallas. HTTP 202 requiere consultar el UUID. Ante error de red, conservar la clave y comprobar el resultado antes de iniciar otra operación.

La interfaz nueva se validó en local. Antes de exponer sobre AWS hay que actualizar el proxy por SSM y comprobar certificado, estáticos y API. Si la conexión falla, usar la ejecución local ensayada y distinguirla de las evidencias AWS publicadas. El video de respaldo debe grabar una ejecución real.

Mantener contacto visual, explicar el resultado antes de abrir código y ceder la palabra nombrando al siguiente responsable. Ensayar las transiciones y el tiempo de las llamadas: crear cuentas y esperar recuperación también consume tiempo de exposición.
