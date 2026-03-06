# J2RV - Traductor educativo de Java simplificado a RISC-V

J2RV toma un código Java simplificado y genera **texto ensamblador RISC-V**.

- No ejecuta el programa Java.
- No ensambla ni enlaza.
- Su objetivo es mostrar, de forma didáctica, cómo se transforma código de alto nivel en instrucciones de bajo nivel.
- El proyecto está consolidado en **un único archivo fuente**: `src/main/java/j2rv/Main.java`.

## Que hace exactamente el programa

El flujo completo es este:

1. **Entrada** (`Main`)
   - Si pasas 1 argumento, lo interpreta como archivo de entrada.
   - Si no pasas argumentos, lee todo desde `stdin`.
2. **Normalización de fuente** (`JavaMainExtractor`)
   - Si detecta un método `void main(...)`, extrae solo el bloque interno de ese `main`.
   - Si no encuentra un `main` válido, deja el texto original tal cual.
3. **Análisis léxico** (`Lexer`)
   - Convierte caracteres en tokens (`int`, identificadores, números, operadores, etc.).
   - Ignora espacios y comentarios `//` y `/* ... */`.
4. **Análisis sintáctico** (`Parser`)
   - Construye un AST (`Program`, `Stmt`, `Expr`) del subconjunto soportado.
5. **Resolución semántica** (`Resolver`)
   - Maneja scopes por bloques.
   - Asigna a cada variable un offset de stack.
   - Verifica uso de variables declaradas y evita redeclaración en el mismo scope.
6. **Generación de código** (`CodeGenerator`)
   - Emite `.text`, `.globl main`, `main:`.
   - Reserva stack frame alineado a 16 bytes.
   - Traduce cada sentencia/expresión a instrucciones RISC-V.
   - Restaura `sp`, retorna `a0 = 0` y `ret`.
7. **Salida** (`Main`)
   - Si pasas 2 argumentos, guarda el asm en el archivo de salida.
   - Si no, lo imprime en `stdout`.

Si ocurre un error de compilación, se lanza `CompileException` con formato:

`Error at line X, column Y: ...`

## Subconjunto de Java soportado

### Formatos de entrada

- Sentencias sueltas:
  - `int a = 1;`
  - `a = a + 1;`
- Clase Java con `main`:
  - `class X { public static void main(String[] args) { ... } }`

### Sentencias

- Declaración: `int x;`, `int x = expr;`
- Asignación: `x = expr;`
- Expresión como sentencia: `expr;`
- Salida:
  - `System.out.println(expr);`
  - `System.out.println();`
- Bloques: `{ ... }`
- Control de flujo:
  - `if (cond) stmt`
  - `if (cond) stmt else stmt`
  - `while (cond) stmt`
  - `for (init; cond; update) stmt`

### Expresiones

- Literales enteros de 32 bits con signo.
- Booleanos: `true` (1), `false` (0).
- Variables.
- Agrupación: `(expr)`.
- Unarios: `-expr`, `!expr`.
- Binarios:
  - Aritmética: `+ - * / %`
  - Comparación: `< <= > >= == !=`
  - Lógicos: `&& ||`

## Semántica real aplicada por el traductor

- **Tipo único efectivo**: entero de 32 bits (`int`).
- **Booleanos**: representados como `0` (falso) y `1` (verdadero).
- **Alcance (scope)**:
  - Cada bloque `{}` abre scope nuevo.
  - No se permite redeclarar una variable en el mismo scope.
  - Sí se permite shadowing en scopes internos.
- **Resolución de nombres**:
  - Asignaciones y lecturas buscan la variable desde el scope más interno hacia afuera.
  - Uso de variable no declarada produce error.
- **`for`**:
  - `initializer`, `condition` y `update` son opcionales.
  - El `initializer` y `update` aceptan declaración, asignación, expresión o `println`.
- **`&&` y `||`**:
  - Se evalúan **sin corto circuito** (siempre evalúan ambos operandos).
- **Orden de evaluación**:
  - Expresiones binarias: primero izquierda, luego derecha.

## Mapeo a RISC-V (resumen exacto)

- **Variables locales**: slots en stack con `lw`/`sw` relativos a `sp`.
- **Offsets grandes (> 12 bits con signo)**: genera dirección temporal con `li` + `add`.
- **`if/else`**: `beqz cond, else_label`, cuerpo `then`, salto a fin, labels.
- **`while`**: label inicio, condición con `beqz`, cuerpo, salto al inicio.
- **`for`**: initializer -> label inicio -> condición -> cuerpo -> update -> salto.
- **Operadores**:
  - `+ - * / %` -> `add/sub/mul/div/rem`
  - Comparaciones -> combinaciones de `slt`, `xori`, `seqz`, `snez`
  - `!x` -> `seqz`
  - `&&` -> normaliza ambos con `snez` y aplica `and`
  - `||` -> `or` y normaliza con `snez`
- **Impresión (`System.out.println`)**:
  - Siempre imprime salto de línea al final.
  - Si hay expresión, imprime decimal **carácter por carácter** con:
    - `a0 = código ASCII`
    - `a7 = 11`
    - `ecall`
  - Maneja caso especial `-2147483648` imprimiendo literal.

## Registros temporales y límite práctico

El asignador de registros temporales usa solo:

- `t0`, `t1`, `t2`, `t3`, `t4`, `t5`

Si una expresión necesita más temporales simultáneos, falla con:

`Expression is too complex for available temporary registers.`

## Requisitos

- JDK 8 o superior

## Compilar

```powershell
javac -encoding UTF-8 -d out src/main/java/j2rv/Main.java
```

## Ejecutar

### 1) Entrada por archivo, salida por consola

```powershell
java -cp out j2rv.Main examples/demo.java
```

### 2) Entrada por archivo, salida a archivo

```powershell
java -cp out j2rv.Main examples/demo.java out/demo.s
```

### 3) Entrada por `stdin`

```powershell
Get-Content examples/demo.java | java -cp out j2rv.Main
```

### 4) Interfaz grafica (sin bash)

```powershell
java -cp out j2rv.Main --gui
```

Desde Eclipse:

1. Importa el proyecto como Java Project.
2. Ejecuta la clase `j2rv.GuiMain` como Java Application.
3. Usa los botones `Abrir .java`, `Traducir` y `Guardar .s`.

## Ejemplo

Entrada (`examples/demo.java`):

```java
public class demo {
    public static void main(String[] args) {
        int a = 3;
        int b = 4;
        int c = a + b;

        if (a > 5) {
            c = c - 1;
        } else {
            c = c + 1;
        }

        System.out.println(c);
    }
}
```

Salida esperada (fragmento representativo):

```asm
    lw t5, 8(sp)
    mv t6, t5
    li t0, -2147483648
    beq t6, t0, print_min_int_2
    ...
    addi a0, t2, 48
    li a7, 11
    ecall
```

## Límites actuales (importante)

- No soporta métodos de usuario, llamadas de función, `return`, `break`, `continue`.
- No soporta objetos, arrays, `String`, `char`, `float`, etc.
- `println` solo para expresiones enteras (o vacío).
- El extractor de `main` busca patrón `void main(...)`; no implementa un parser completo de clases Java.
