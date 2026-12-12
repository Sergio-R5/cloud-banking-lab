# Guion de defensa por rol

Propuesta de diez minutos **incluyendo la demo**, más cinco de preguntas, sujeta al tiempo que confirme el profesor. El archivo conserva 35 diapositivas como material de apoyo: seleccionar las indicadas y abrir las demás para ampliar o responder preguntas. No recorrer las 35 durante diez minutos.

| Tiempo | Expone | Diapositivas de apoyo | Mensaje y evidencia |
|---|---|---|---|
| 0:00–1:00 | Ulises Estepa, PM | 1–5; priorizar 3 y 4 | Equipo, problema y valor. Una respuesta perdida puede dejar una transferencia incierta. Proponemos comprobar su resultado y recuperar sin duplicar dinero. |
| 1:00–2:30 | Maximiliano Rubio, Backend | 6–14; priorizar 7, 8 y 12 | Java/Python según condiciones, responsabilidades del gateway y una decisión de la Saga. Java se sostiene por continuidad e integración probada. |
| 2:30–3:30 | Martín Vera, DB | 15–20; priorizar 15 y 20 | Bloqueos e idempotencia, saldo conservado y restauración. Separar miles de registros en CI de la prueba AWS de 112 transferencias. |
| 3:30–5:00 | Sergio Rubio, Cloud Security | 21–26; priorizar 21, 24 y 25 | HTTPS, IAM y SQS; carga breve con 48 clientes. Base aproximada 20,5 USD más variables. Explicar qué falta cotizar para alta disponibilidad. |
| 5:00–9:00 | Ulises opera; Maximiliano y Martín explican | 27 y navegador /demo/ | Crear dos cuentas, transferir, rechazar por fondos, repetir/conflicto de clave, concurrencia y falla/recuperación. Si se reduce el tiempo, mantener éxito, idempotencia y concurrencia y usar evidencia para los demás casos. |
| 9:00–10:00 | Ulises, con Sergio si corresponde | 28–29 | Límites: sin autenticación de clientes, instancia única, débito tardío residual, RTO completo pendiente y validación de la nueva interfaz en AWS por realizar. |
| Preguntas | Responde el dueño del tema | 30–35 y material de apoyo | Resultados, código y fuentes. El anexo respalda la demo en vivo. |

## Apertura sugerida, unos 60 segundos

Somos el Equipo Alan Turing. Una transferencia puede descontar dinero y perder la respuesta antes de confirmar el abono. Repetirla sin control puede duplicar movimientos y dificulta explicar qué ocurrió. Nuestra prueba de concepto muestra cómo coordinar esas operaciones, conservar su historial y recuperarlas o compensarlas ante fallas. La ejecutamos en AWS y la evaluamos con transferencias concurrentes, solicitudes repetidas y recuperación de datos. El valor para un equipo bancario es poder ensayar decisiones de integridad y resiliencia con evidencia verificable antes de evolucionar la solución. Hoy es un laboratorio con fondos ficticios: autenticación de clientes y alta disponibilidad requieren una siguiente etapa. En la demostración mostraremos qué sucede cuando una transferencia funciona y cuando algo falla.

## Preparación por integrante

- **Ulises:** seleccionar diapositivas, operar la interfaz y registrar tres checkpoints reales con fecha, participantes, acuerdos y evidencias. Registrar los dos ensayos y el video cuando efectivamente se realicen. El material preparado no demuestra que una reunión ocurrió.
- **Maximiliano:** explicar gateway, estados finales/en curso, hasta tres intentos totales e idempotencia. El benchmark cubre cuentas, no dos plataformas completas ni cold starts Lambda. Python también tiene Decimal.
- **Martín:** explicar bloqueos, restricción no negativa, un débito por operación y conservación final del dinero. Restaurar un respaldo no mide el RTO completo. El RPO de 24 h depende del respaldo diario exitoso.
- **Sergio:** explicar CIDR y salida por Internet Gateway sin NAT en este diseño público, IAM, HTTPS y costos. T3.medium aumenta RAM, no cantidad de vCPU ni línea base. Dos EC2 no eliminan una base Single-AZ; Fargate requiere réplicas. Budget de 10 USD es alerta, no gasto ni tope.

## Operación de la demo

Seguir [DEMO_WEB.md](../../DEMO_WEB.md). Usar datos nuevos y un único operador. Ingresar el token fuera de proyección, no grabarlo y restaurar el modo normal después de probar fallas. HTTP 202 requiere consultar el UUID. Ante error de red, conservar la clave y comprobar el resultado antes de iniciar otra operación.

La interfaz nueva se validó en local. Antes de exponer sobre AWS hay que actualizar el proxy por SSM y comprobar certificado, estáticos y API. Si la conexión falla, usar la ejecución local ensayada y distinguirla de las evidencias AWS publicadas. El video de respaldo debe grabar una ejecución real.

Mantener contacto visual, explicar el resultado antes de abrir código y ceder la palabra nombrando al siguiente responsable. Ensayar las transiciones y el tiempo de las llamadas: crear cuentas y esperar recuperación también consume tiempo de exposición.
