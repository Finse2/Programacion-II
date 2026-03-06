package j2rv;

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args.length >= 1 && ("--gui".equals(args[0]) || "-g".equals(args[0]))) {
            GuiMain.main(new String[0]);
            return;
        }

        try {
            String source = readSource(args);
            String assembly = Translator.translate(source);

            if (args.length >= 2) {
                Path outputPath = Paths.get(args[1]);
                Files.write(outputPath, assembly.getBytes(StandardCharsets.UTF_8));
            } else {
                System.out.print(assembly);
            }
        } catch (CompileException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("I/O error: " + ex.getMessage());
            System.exit(1);
        }
    }

    private static String readSource(String[] args) throws IOException {
        if (args.length >= 1) {
            byte[] bytes = Files.readAllBytes(Paths.get(args[0]));
            return new String(bytes, StandardCharsets.UTF_8);
        }

        byte[] stdin = readAllBytes(System.in);
        return new String(stdin, StandardCharsets.UTF_8);
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}

final class GuiMain {
    private GuiMain() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                new TranslatorFrame().setVisible(true);
            }
        });
    }

    private static final class TranslatorFrame extends JFrame {
        private final JTextArea sourceArea = new JTextArea();
        private final JTextArea outputArea = new JTextArea();
        private final JLabel statusLabel = new JLabel("Listo.");

        private Path currentSourcePath;
        private Path currentOutputPath;

        TranslatorFrame() {
            super("J2RV - Interfaz grafica");
            setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            setMinimumSize(new Dimension(1000, 700));

            configureAreas();
            setLayout(new BorderLayout(8, 8));
            add(buildToolbar(), BorderLayout.NORTH);
            add(buildEditors(), BorderLayout.CENTER);
            add(buildStatusBar(), BorderLayout.SOUTH);

            sourceArea.setText(defaultTemplate());
            pack();
            setLocationRelativeTo(null);
        }

        private void configureAreas() {
            Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 14);
            sourceArea.setFont(mono);
            outputArea.setFont(mono);
            outputArea.setEditable(false);
        }

        private JPanel buildToolbar() {
            JButton openButton = new JButton("Abrir .java");
            JButton translateButton = new JButton("Traducir");
            JButton saveButton = new JButton("Guardar .s");
            JButton clearButton = new JButton("Limpiar");

            openButton.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    openSourceFile();
                }
            });
            translateButton.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    translateFromEditor();
                }
            });
            saveButton.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    saveAssembly();
                }
            });
            clearButton.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    sourceArea.setText("");
                    outputArea.setText("");
                    statusLabel.setText("Editor limpiado.");
                }
            });

            JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
            panel.add(openButton);
            panel.add(translateButton);
            panel.add(saveButton);
            panel.add(clearButton);
            return panel;
        }

        private JSplitPane buildEditors() {
            JScrollPane inputScroll = new JScrollPane(sourceArea);
            inputScroll.setBorder(BorderFactory.createTitledBorder("Fuente Java"));

            JScrollPane outputScroll = new JScrollPane(outputArea);
            outputScroll.setBorder(BorderFactory.createTitledBorder("Salida RISC-V"));

            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, inputScroll, outputScroll);
            split.setResizeWeight(0.55);
            split.setContinuousLayout(true);
            return split;
        }

        private JPanel buildStatusBar() {
            JPanel panel = new JPanel(new BorderLayout());
            panel.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 6));
            panel.add(statusLabel, BorderLayout.WEST);
            return panel;
        }

        private void openSourceFile() {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("Selecciona archivo Java");
            chooser.setFileFilter(new FileNameExtensionFilter("Java (*.java)", "java"));

            if (currentSourcePath != null) {
                Path parent = currentSourcePath.getParent();
                if (parent != null) {
                    chooser.setCurrentDirectory(parent.toFile());
                }
            }

            int result = chooser.showOpenDialog(this);
            if (result != JFileChooser.APPROVE_OPTION) {
                return;
            }

            Path selected = chooser.getSelectedFile().toPath();
            try {
                byte[] bytes = Files.readAllBytes(selected);
                sourceArea.setText(new String(bytes, StandardCharsets.UTF_8));
                currentSourcePath = selected;
                statusLabel.setText("Fuente cargada: " + selected.toString());
            } catch (IOException ex) {
                showError("No se pudo abrir el archivo.\n" + ex.getMessage());
            }
        }

        private void translateFromEditor() {
            String source = sourceArea.getText();
            if (source.trim().isEmpty()) {
                showError("No hay codigo fuente para traducir.");
                return;
            }

            try {
                String assembly = Translator.translate(source);
                outputArea.setText(assembly);
                statusLabel.setText("Traduccion completada.");
            } catch (CompileException ex) {
                outputArea.setText("");
                showError(ex.getMessage());
            }
        }

        private void saveAssembly() {
            String assembly = outputArea.getText();
            if (assembly.trim().isEmpty()) {
                showError("No hay salida asm para guardar. Ejecuta 'Traducir' primero.");
                return;
            }

            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("Guardar ensamblador");
            chooser.setFileFilter(new FileNameExtensionFilter("RISC-V asm (*.s)", "s"));

            Path defaultPath = suggestedOutputPath();
            chooser.setSelectedFile(defaultPath.toFile());
            if (currentOutputPath != null) {
                Path parent = currentOutputPath.getParent();
                if (parent != null) {
                    chooser.setCurrentDirectory(parent.toFile());
                }
            }

            int result = chooser.showSaveDialog(this);
            if (result != JFileChooser.APPROVE_OPTION) {
                return;
            }

            Path selected = chooser.getSelectedFile().toPath();
            if (!selected.toString().toLowerCase().endsWith(".s")) {
                selected = Paths.get(selected.toString() + ".s");
            }

            try {
                Files.write(selected, assembly.getBytes(StandardCharsets.UTF_8));
                currentOutputPath = selected;
                statusLabel.setText("Asm guardado: " + selected.toString());
            } catch (IOException ex) {
                showError("No se pudo guardar el archivo.\n" + ex.getMessage());
            }
        }

        private Path suggestedOutputPath() {
            if (currentSourcePath != null) {
                String fileName = currentSourcePath.getFileName().toString();
                int dot = fileName.lastIndexOf('.');
                String baseName = dot >= 0 ? fileName.substring(0, dot) : fileName;
                Path parent = currentSourcePath.getParent();
                if (parent != null) {
                    return parent.resolve(baseName + ".s");
                }
            }
            return Paths.get("out.s");
        }

        private void showError(String message) {
            statusLabel.setText("Error.");
            JOptionPane.showMessageDialog(this, message, "J2RV", JOptionPane.ERROR_MESSAGE);
        }

        private String defaultTemplate() {
            return "public class Demo {\n"
                + "    public static void main(String[] args) {\n"
                + "        int a = 3;\n"
                + "        int b = 4;\n"
                + "        int c = a + b;\n"
                + "        System.out.println(c);\n"
                + "    }\n"
                + "}\n";
        }
    }
}

final class CompileException extends RuntimeException {
    public CompileException(String message) {
        super(message);
    }

    public static CompileException at(Token token, String message) {
        return new CompileException(
            "Error at line " + token.line() + ", column " + token.column() + ": " + message
        );
    }

    public static CompileException at(int line, int column, String message) {
        return new CompileException(
            "Error at line " + line + ", column " + column + ": " + message
        );
    }
}

enum TokenType {
    LEFT_PAREN,
    RIGHT_PAREN,
    LEFT_BRACE,
    RIGHT_BRACE,
    SEMICOLON,
    COMMA,
    DOT,

    PLUS,
    MINUS,
    STAR,
    SLASH,
    PERCENT,

    BANG,
    BANG_EQUAL,
    EQUAL,
    EQUAL_EQUAL,
    LESS,
    LESS_EQUAL,
    GREATER,
    GREATER_EQUAL,
    AND_AND,
    OR_OR,

    IDENTIFIER,
    NUMBER,

    INT,
    IF,
    ELSE,
    WHILE,
    FOR,
    TRUE,
    FALSE,

    EOF
}

final class Token {
    private final TokenType type;
    private final String lexeme;
    private final int line;
    private final int column;

    public Token(TokenType type, String lexeme, int line, int column) {
        this.type = type;
        this.lexeme = lexeme;
        this.line = line;
        this.column = column;
    }

    public TokenType type() {
        return type;
    }

    public String lexeme() {
        return lexeme;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }
}

interface Expr {
    Token token();

    final class Literal implements Expr {
        private final Token token;
        private final int value;

        public Literal(Token token, int value) {
            this.token = token;
            this.value = value;
        }

        @Override
        public Token token() {
            return token;
        }

        public int value() {
            return value;
        }
    }

    final class Variable implements Expr {
        private final Token name;
        private int offset = -1;

        public Variable(Token name) {
            this.name = name;
        }

        @Override
        public Token token() {
            return name;
        }

        public Token name() {
            return name;
        }

        public int offset() {
            return offset;
        }

        public void setOffset(int offset) {
            this.offset = offset;
        }
    }

    final class Unary implements Expr {
        private final Token operator;
        private final Expr right;

        public Unary(Token operator, Expr right) {
            this.operator = operator;
            this.right = right;
        }

        @Override
        public Token token() {
            return operator;
        }

        public Token operator() {
            return operator;
        }

        public Expr right() {
            return right;
        }
    }

    final class Binary implements Expr {
        private final Expr left;
        private final Token operator;
        private final Expr right;

        public Binary(Expr left, Token operator, Expr right) {
            this.left = left;
            this.operator = operator;
            this.right = right;
        }

        @Override
        public Token token() {
            return operator;
        }

        public Expr left() {
            return left;
        }

        public Token operator() {
            return operator;
        }

        public Expr right() {
            return right;
        }
    }

    final class Grouping implements Expr {
        private final Token token;
        private final Expr expression;

        public Grouping(Token token, Expr expression) {
            this.token = token;
            this.expression = expression;
        }

        @Override
        public Token token() {
            return token;
        }

        public Expr expression() {
            return expression;
        }
    }
}

interface Stmt {
    Token token();

    final class Block implements Stmt {
        private final Token token;
        private final List<Stmt> statements;

        public Block(Token token, List<Stmt> statements) {
            this.token = token;
            this.statements = statements;
        }

        @Override
        public Token token() {
            return token;
        }

        public List<Stmt> statements() {
            return statements;
        }
    }

    final class VarDecl implements Stmt {
        private final Token name;
        private final Expr initializer;
        private int offset = -1;

        public VarDecl(Token name, Expr initializer) {
            this.name = name;
            this.initializer = initializer;
        }

        @Override
        public Token token() {
            return name;
        }

        public Token name() {
            return name;
        }

        public Expr initializer() {
            return initializer;
        }

        public int offset() {
            return offset;
        }

        public void setOffset(int offset) {
            this.offset = offset;
        }
    }

    final class Assignment implements Stmt {
        private final Token name;
        private final Expr value;
        private int offset = -1;

        public Assignment(Token name, Expr value) {
            this.name = name;
            this.value = value;
        }

        @Override
        public Token token() {
            return name;
        }

        public Token name() {
            return name;
        }

        public Expr value() {
            return value;
        }

        public int offset() {
            return offset;
        }

        public void setOffset(int offset) {
            this.offset = offset;
        }
    }

    final class ExpressionStmt implements Stmt {
        private final Token token;
        private final Expr expression;

        public ExpressionStmt(Token token, Expr expression) {
            this.token = token;
            this.expression = expression;
        }

        @Override
        public Token token() {
            return token;
        }

        public Expr expression() {
            return expression;
        }
    }

    final class Println implements Stmt {
        private final Token token;
        private final Expr value;

        public Println(Token token, Expr value) {
            this.token = token;
            this.value = value;
        }

        @Override
        public Token token() {
            return token;
        }

        public Expr value() {
            return value;
        }
    }

    final class If implements Stmt {
        private final Token token;
        private final Expr condition;
        private final Stmt thenBranch;
        private final Stmt elseBranch;

        public If(Token token, Expr condition, Stmt thenBranch, Stmt elseBranch) {
            this.token = token;
            this.condition = condition;
            this.thenBranch = thenBranch;
            this.elseBranch = elseBranch;
        }

        @Override
        public Token token() {
            return token;
        }

        public Expr condition() {
            return condition;
        }

        public Stmt thenBranch() {
            return thenBranch;
        }

        public Stmt elseBranch() {
            return elseBranch;
        }
    }

    final class While implements Stmt {
        private final Token token;
        private final Expr condition;
        private final Stmt body;

        public While(Token token, Expr condition, Stmt body) {
            this.token = token;
            this.condition = condition;
            this.body = body;
        }

        @Override
        public Token token() {
            return token;
        }

        public Expr condition() {
            return condition;
        }

        public Stmt body() {
            return body;
        }
    }

    final class For implements Stmt {
        private final Token token;
        private final Stmt initializer;
        private final Expr condition;
        private final Stmt update;
        private final Stmt body;

        public For(Token token, Stmt initializer, Expr condition, Stmt update, Stmt body) {
            this.token = token;
            this.initializer = initializer;
            this.condition = condition;
            this.update = update;
            this.body = body;
        }

        @Override
        public Token token() {
            return token;
        }

        public Stmt initializer() {
            return initializer;
        }

        public Expr condition() {
            return condition;
        }

        public Stmt update() {
            return update;
        }

        public Stmt body() {
            return body;
        }
    }
}

final class Program {
    private final List<Stmt> statements;

    public Program(List<Stmt> statements) {
        this.statements = statements;
    }

    public List<Stmt> statements() {
        return statements;
    }
}

final class RegisterAllocator {
    private final Deque<String> free = new ArrayDeque<String>();
    private final Set<String> inUse = new HashSet<String>();

    public RegisterAllocator() {
        free.addLast("t0");
        free.addLast("t1");
        free.addLast("t2");
        free.addLast("t3");
        free.addLast("t4");
        free.addLast("t5");
    }

    public String acquire(Token token) {
        if (free.isEmpty()) {
            throw CompileException.at(token, "Expression is too complex for available temporary registers.");
        }
        String reg = free.removeLast();
        inUse.add(reg);
        return reg;
    }

    public void release(String reg) {
        if (reg == null) {
            return;
        }
        if (inUse.remove(reg)) {
            free.addLast(reg);
        }
    }
}

final class Lexer {
    private static final Map<String, TokenType> KEYWORDS = buildKeywords();

    private final String source;
    private final List<Token> tokens = new ArrayList<Token>();

    private int current;
    private int line = 1;
    private int column = 1;

    public Lexer(String source) {
        this.source = source;
    }

    public List<Token> lex() {
        while (!isAtEnd()) {
            scanToken();
        }
        tokens.add(new Token(TokenType.EOF, "", line, column));
        return tokens;
    }

    private static Map<String, TokenType> buildKeywords() {
        Map<String, TokenType> map = new HashMap<String, TokenType>();
        map.put("int", TokenType.INT);
        map.put("if", TokenType.IF);
        map.put("else", TokenType.ELSE);
        map.put("while", TokenType.WHILE);
        map.put("for", TokenType.FOR);
        map.put("true", TokenType.TRUE);
        map.put("false", TokenType.FALSE);
        return map;
    }

    private void scanToken() {
        int tokenLine = line;
        int tokenColumn = column;
        int tokenStart = current;

        char c = advance();
        switch (c) {
            case '(': add(TokenType.LEFT_PAREN, "(", tokenLine, tokenColumn); break;
            case ')': add(TokenType.RIGHT_PAREN, ")", tokenLine, tokenColumn); break;
            case '{': add(TokenType.LEFT_BRACE, "{", tokenLine, tokenColumn); break;
            case '}': add(TokenType.RIGHT_BRACE, "}", tokenLine, tokenColumn); break;
            case ';': add(TokenType.SEMICOLON, ";", tokenLine, tokenColumn); break;
            case ',': add(TokenType.COMMA, ",", tokenLine, tokenColumn); break;
            case '.': add(TokenType.DOT, ".", tokenLine, tokenColumn); break;
            case '+': add(TokenType.PLUS, "+", tokenLine, tokenColumn); break;
            case '-': add(TokenType.MINUS, "-", tokenLine, tokenColumn); break;
            case '*': add(TokenType.STAR, "*", tokenLine, tokenColumn); break;
            case '%': add(TokenType.PERCENT, "%", tokenLine, tokenColumn); break;
            case '!':
                add(match('=') ? TokenType.BANG_EQUAL : TokenType.BANG, source.substring(tokenStart, current), tokenLine, tokenColumn);
                break;
            case '=':
                add(match('=') ? TokenType.EQUAL_EQUAL : TokenType.EQUAL, source.substring(tokenStart, current), tokenLine, tokenColumn);
                break;
            case '<':
                add(match('=') ? TokenType.LESS_EQUAL : TokenType.LESS, source.substring(tokenStart, current), tokenLine, tokenColumn);
                break;
            case '>':
                add(match('=') ? TokenType.GREATER_EQUAL : TokenType.GREATER, source.substring(tokenStart, current), tokenLine, tokenColumn);
                break;
            case '&':
                if (match('&')) {
                    add(TokenType.AND_AND, "&&", tokenLine, tokenColumn);
                } else {
                    throw CompileException.at(tokenLine, tokenColumn, "Expected '&' to complete '&&'.");
                }
                break;
            case '|':
                if (match('|')) {
                    add(TokenType.OR_OR, "||", tokenLine, tokenColumn);
                } else {
                    throw CompileException.at(tokenLine, tokenColumn, "Expected '|' to complete '||'.");
                }
                break;
            case '/':
                if (match('/')) {
                    skipLineComment();
                } else if (match('*')) {
                    skipBlockComment(tokenLine, tokenColumn);
                } else {
                    add(TokenType.SLASH, "/", tokenLine, tokenColumn);
                }
                break;
            case ' ':
            case '\r':
            case '\t':
            case '\n':
                break;
            default:
                if (isDigit(c)) {
                    scanNumber(tokenStart, tokenLine, tokenColumn);
                } else if (isAlpha(c)) {
                    scanIdentifier(tokenStart, tokenLine, tokenColumn);
                } else {
                    throw CompileException.at(tokenLine, tokenColumn, "Unexpected character '" + c + "'.");
                }
        }
    }

    private void scanNumber(int tokenStart, int tokenLine, int tokenColumn) {
        while (isDigit(peek())) {
            advance();
        }
        String lexeme = source.substring(tokenStart, current);
        try {
            Integer.parseInt(lexeme);
        } catch (NumberFormatException ex) {
            throw CompileException.at(tokenLine, tokenColumn, "Integer literal out of range: " + lexeme);
        }
        add(TokenType.NUMBER, lexeme, tokenLine, tokenColumn);
    }

    private void scanIdentifier(int tokenStart, int tokenLine, int tokenColumn) {
        while (isAlphaNumeric(peek())) {
            advance();
        }
        String lexeme = source.substring(tokenStart, current);
        TokenType type = KEYWORDS.get(lexeme);
        add(type == null ? TokenType.IDENTIFIER : type, lexeme, tokenLine, tokenColumn);
    }

    private void skipLineComment() {
        while (!isAtEnd() && peek() != '\n') {
            advance();
        }
    }

    private void skipBlockComment(int tokenLine, int tokenColumn) {
        while (!isAtEnd()) {
            char c = advance();
            if (c == '*' && match('/')) {
                return;
            }
        }
        throw CompileException.at(tokenLine, tokenColumn, "Unterminated block comment.");
    }

    private boolean match(char expected) {
        if (isAtEnd() || source.charAt(current) != expected) {
            return false;
        }
        advance();
        return true;
    }

    private char advance() {
        char c = source.charAt(current);
        current++;
        if (c == '\n') {
            line++;
            column = 1;
        } else {
            column++;
        }
        return c;
    }

    private char peek() {
        if (isAtEnd()) {
            return '\0';
        }
        return source.charAt(current);
    }

    private boolean isAtEnd() {
        return current >= source.length();
    }

    private boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private boolean isAlpha(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    private boolean isAlphaNumeric(char c) {
        return isAlpha(c) || isDigit(c);
    }

    private void add(TokenType type, String lexeme, int tokenLine, int tokenColumn) {
        tokens.add(new Token(type, lexeme, tokenLine, tokenColumn));
    }
}

final class Parser {
    private final List<Token> tokens;
    private int current;

    public Parser(List<Token> tokens) {
        this.tokens = tokens;
    }

    public Program parseProgram() {
        List<Stmt> statements = new ArrayList<Stmt>();
        while (!check(TokenType.EOF)) {
            statements.add(parseStatement());
        }
        return new Program(statements);
    }

    private Stmt parseStatement() {
        if (match(TokenType.LEFT_BRACE)) {
            return parseBlock(previous());
        }
        if (match(TokenType.INT)) {
            return parseVarDecl(true);
        }
        if (match(TokenType.IF)) {
            return parseIf(previous());
        }
        if (match(TokenType.WHILE)) {
            return parseWhile(previous());
        }
        if (match(TokenType.FOR)) {
            return parseFor(previous());
        }
        return parseSimpleStatement(true);
    }

    private Stmt parseBlock(Token openBrace) {
        List<Stmt> statements = new ArrayList<Stmt>();
        while (!check(TokenType.RIGHT_BRACE) && !check(TokenType.EOF)) {
            statements.add(parseStatement());
        }
        consume(TokenType.RIGHT_BRACE, "Expected '}' after block.");
        return new Stmt.Block(openBrace, statements);
    }

    private Stmt parseVarDecl(boolean expectSemicolon) {
        Token name = consume(TokenType.IDENTIFIER, "Expected variable name after 'int'.");
        Expr initializer = null;
        if (match(TokenType.EQUAL)) {
            initializer = parseExpression();
        }
        if (expectSemicolon) {
            consume(TokenType.SEMICOLON, "Expected ';' after variable declaration.");
        }
        return new Stmt.VarDecl(name, initializer);
    }

    private Stmt parseIf(Token ifToken) {
        consume(TokenType.LEFT_PAREN, "Expected '(' after 'if'.");
        Expr condition = parseExpression();
        consume(TokenType.RIGHT_PAREN, "Expected ')' after if condition.");
        Stmt thenBranch = parseStatement();
        Stmt elseBranch = null;
        if (match(TokenType.ELSE)) {
            elseBranch = parseStatement();
        }
        return new Stmt.If(ifToken, condition, thenBranch, elseBranch);
    }

    private Stmt parseWhile(Token whileToken) {
        consume(TokenType.LEFT_PAREN, "Expected '(' after 'while'.");
        Expr condition = parseExpression();
        consume(TokenType.RIGHT_PAREN, "Expected ')' after while condition.");
        Stmt body = parseStatement();
        return new Stmt.While(whileToken, condition, body);
    }

    private Stmt parseFor(Token forToken) {
        consume(TokenType.LEFT_PAREN, "Expected '(' after 'for'.");

        Stmt initializer = null;
        if (!check(TokenType.SEMICOLON)) {
            if (match(TokenType.INT)) {
                initializer = parseVarDecl(false);
            } else {
                initializer = parseSimpleStatement(false);
            }
        }
        consume(TokenType.SEMICOLON, "Expected ';' after for initializer.");

        Expr condition = null;
        if (!check(TokenType.SEMICOLON)) {
            condition = parseExpression();
        }
        consume(TokenType.SEMICOLON, "Expected ';' after for condition.");

        Stmt update = null;
        if (!check(TokenType.RIGHT_PAREN)) {
            update = parseSimpleStatement(false);
        }
        consume(TokenType.RIGHT_PAREN, "Expected ')' after for update.");

        Stmt body = parseStatement();
        return new Stmt.For(forToken, initializer, condition, update, body);
    }

    private Stmt parseSimpleStatement(boolean expectSemicolon) {
        if (isPrintlnCallStart()) {
            return parsePrintln(expectSemicolon);
        }

        if (check(TokenType.IDENTIFIER) && checkNext(TokenType.EQUAL)) {
            Token name = advance();
            advance();
            Expr value = parseExpression();
            if (expectSemicolon) {
                consume(TokenType.SEMICOLON, "Expected ';' after assignment.");
            }
            return new Stmt.Assignment(name, value);
        }

        Token start = peek();
        Expr expression = parseExpression();
        if (expectSemicolon) {
            consume(TokenType.SEMICOLON, "Expected ';' after expression.");
        }
        return new Stmt.ExpressionStmt(start, expression);
    }

    private Stmt parsePrintln(boolean expectSemicolon) {
        Token systemToken = consume(TokenType.IDENTIFIER, "Expected 'System' in println call.");
        if (!"System".equals(systemToken.lexeme())) {
            throw CompileException.at(systemToken, "Expected 'System' in println call.");
        }

        consume(TokenType.DOT, "Expected '.' after 'System'.");

        Token outToken = consume(TokenType.IDENTIFIER, "Expected 'out' in println call.");
        if (!"out".equals(outToken.lexeme())) {
            throw CompileException.at(outToken, "Expected 'out' in println call.");
        }

        consume(TokenType.DOT, "Expected '.' after 'System.out'.");

        Token printlnToken = consume(TokenType.IDENTIFIER, "Expected 'println' in println call.");
        if (!"println".equals(printlnToken.lexeme())) {
            throw CompileException.at(printlnToken, "Expected 'println' in println call.");
        }

        consume(TokenType.LEFT_PAREN, "Expected '(' after 'System.out.println'.");
        Expr value = null;
        if (!check(TokenType.RIGHT_PAREN)) {
            value = parseExpression();
        }
        consume(TokenType.RIGHT_PAREN, "Expected ')' after println argument.");

        if (expectSemicolon) {
            consume(TokenType.SEMICOLON, "Expected ';' after println call.");
        }
        return new Stmt.Println(systemToken, value);
    }

    private boolean isPrintlnCallStart() {
        return checkIdentifierAt(0, "System")
            && checkAt(1, TokenType.DOT)
            && checkIdentifierAt(2, "out")
            && checkAt(3, TokenType.DOT)
            && checkIdentifierAt(4, "println")
            && checkAt(5, TokenType.LEFT_PAREN);
    }

    private Expr parseExpression() {
        return parseOr();
    }

    private Expr parseOr() {
        Expr expression = parseAnd();
        while (match(TokenType.OR_OR)) {
            Token operator = previous();
            Expr right = parseAnd();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseAnd() {
        Expr expression = parseEquality();
        while (match(TokenType.AND_AND)) {
            Token operator = previous();
            Expr right = parseEquality();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseEquality() {
        Expr expression = parseComparison();
        while (match(TokenType.EQUAL_EQUAL, TokenType.BANG_EQUAL)) {
            Token operator = previous();
            Expr right = parseComparison();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseComparison() {
        Expr expression = parseTerm();
        while (match(TokenType.LESS, TokenType.LESS_EQUAL, TokenType.GREATER, TokenType.GREATER_EQUAL)) {
            Token operator = previous();
            Expr right = parseTerm();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseTerm() {
        Expr expression = parseFactor();
        while (match(TokenType.PLUS, TokenType.MINUS)) {
            Token operator = previous();
            Expr right = parseFactor();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseFactor() {
        Expr expression = parseUnary();
        while (match(TokenType.STAR, TokenType.SLASH, TokenType.PERCENT)) {
            Token operator = previous();
            Expr right = parseUnary();
            expression = new Expr.Binary(expression, operator, right);
        }
        return expression;
    }

    private Expr parseUnary() {
        if (match(TokenType.BANG, TokenType.MINUS)) {
            Token operator = previous();
            Expr right = parseUnary();
            return new Expr.Unary(operator, right);
        }
        return parsePrimary();
    }

    private Expr parsePrimary() {
        if (match(TokenType.NUMBER)) {
            Token number = previous();
            return new Expr.Literal(number, Integer.parseInt(number.lexeme()));
        }
        if (match(TokenType.TRUE)) {
            return new Expr.Literal(previous(), 1);
        }
        if (match(TokenType.FALSE)) {
            return new Expr.Literal(previous(), 0);
        }
        if (match(TokenType.IDENTIFIER)) {
            return new Expr.Variable(previous());
        }
        if (match(TokenType.LEFT_PAREN)) {
            Token leftParen = previous();
            Expr expression = parseExpression();
            consume(TokenType.RIGHT_PAREN, "Expected ')' after expression.");
            return new Expr.Grouping(leftParen, expression);
        }
        throw CompileException.at(peek(), "Expected expression.");
    }

    private boolean match(TokenType... types) {
        for (TokenType type : types) {
            if (check(type)) {
                advance();
                return true;
            }
        }
        return false;
    }

    private Token consume(TokenType type, String message) {
        if (check(type)) {
            return advance();
        }
        throw CompileException.at(peek(), message);
    }

    private boolean check(TokenType type) {
        return peek().type() == type;
    }

    private boolean checkAt(int offset, TokenType type) {
        int index = current + offset;
        if (index < 0 || index >= tokens.size()) {
            return false;
        }
        return tokens.get(index).type() == type;
    }

    private boolean checkIdentifierAt(int offset, String lexeme) {
        int index = current + offset;
        if (index < 0 || index >= tokens.size()) {
            return false;
        }
        Token token = tokens.get(index);
        return token.type() == TokenType.IDENTIFIER && lexeme.equals(token.lexeme());
    }

    private boolean checkNext(TokenType type) {
        if (current + 1 >= tokens.size()) {
            return false;
        }
        return tokens.get(current + 1).type() == type;
    }

    private Token advance() {
        if (!check(TokenType.EOF)) {
            current++;
        }
        return previous();
    }

    private Token peek() {
        return tokens.get(current);
    }

    private Token previous() {
        return tokens.get(current - 1);
    }
}

final class Resolver {
    private final Deque<Map<String, Integer>> scopes = new ArrayDeque<Map<String, Integer>>();
    private int nextOffset;

    public int resolve(Program program) {
        beginScope();
        for (Stmt statement : program.statements()) {
            resolveStatement(statement);
        }
        endScope();
        return alignTo16(nextOffset);
    }

    private void resolveStatement(Stmt statement) {
        if (statement instanceof Stmt.Block) {
            resolveBlock((Stmt.Block) statement);
            return;
        }
        if (statement instanceof Stmt.VarDecl) {
            resolveVarDecl((Stmt.VarDecl) statement);
            return;
        }
        if (statement instanceof Stmt.Assignment) {
            resolveAssignment((Stmt.Assignment) statement);
            return;
        }
        if (statement instanceof Stmt.ExpressionStmt) {
            resolveExpression(((Stmt.ExpressionStmt) statement).expression());
            return;
        }
        if (statement instanceof Stmt.Println) {
            resolvePrintln((Stmt.Println) statement);
            return;
        }
        if (statement instanceof Stmt.If) {
            resolveIf((Stmt.If) statement);
            return;
        }
        if (statement instanceof Stmt.While) {
            resolveWhile((Stmt.While) statement);
            return;
        }
        if (statement instanceof Stmt.For) {
            resolveFor((Stmt.For) statement);
            return;
        }
        throw CompileException.at(statement.token(), "Unsupported statement type.");
    }

    private void resolveBlock(Stmt.Block block) {
        beginScope();
        for (Stmt statement : block.statements()) {
            resolveStatement(statement);
        }
        endScope();
    }

    private void resolveVarDecl(Stmt.VarDecl declaration) {
        Map<String, Integer> scope = scopes.peek();
        String name = declaration.name().lexeme();
        if (scope.containsKey(name)) {
            throw CompileException.at(declaration.name(), "Variable '" + name + "' is already declared in this scope.");
        }

        int offset = nextOffset;
        nextOffset += 4;
        scope.put(name, Integer.valueOf(offset));
        declaration.setOffset(offset);

        if (declaration.initializer() != null) {
            resolveExpression(declaration.initializer());
        }
    }

    private void resolveAssignment(Stmt.Assignment assignment) {
        assignment.setOffset(lookupOffset(assignment.name()));
        resolveExpression(assignment.value());
    }

    private void resolvePrintln(Stmt.Println printlnStatement) {
        if (printlnStatement.value() != null) {
            resolveExpression(printlnStatement.value());
        }
    }

    private void resolveIf(Stmt.If ifStatement) {
        resolveExpression(ifStatement.condition());
        resolveStatement(ifStatement.thenBranch());
        if (ifStatement.elseBranch() != null) {
            resolveStatement(ifStatement.elseBranch());
        }
    }

    private void resolveWhile(Stmt.While whileStatement) {
        resolveExpression(whileStatement.condition());
        resolveStatement(whileStatement.body());
    }

    private void resolveFor(Stmt.For forStatement) {
        beginScope();
        if (forStatement.initializer() != null) {
            resolveStatement(forStatement.initializer());
        }
        if (forStatement.condition() != null) {
            resolveExpression(forStatement.condition());
        }
        if (forStatement.update() != null) {
            resolveStatement(forStatement.update());
        }
        resolveStatement(forStatement.body());
        endScope();
    }

    private void resolveExpression(Expr expression) {
        if (expression instanceof Expr.Literal) {
            return;
        }
        if (expression instanceof Expr.Variable) {
            Expr.Variable variable = (Expr.Variable) expression;
            variable.setOffset(lookupOffset(variable.name()));
            return;
        }
        if (expression instanceof Expr.Unary) {
            resolveExpression(((Expr.Unary) expression).right());
            return;
        }
        if (expression instanceof Expr.Binary) {
            Expr.Binary binary = (Expr.Binary) expression;
            resolveExpression(binary.left());
            resolveExpression(binary.right());
            return;
        }
        if (expression instanceof Expr.Grouping) {
            resolveExpression(((Expr.Grouping) expression).expression());
            return;
        }
        throw CompileException.at(expression.token(), "Unsupported expression type.");
    }

    private int lookupOffset(Token name) {
        for (Map<String, Integer> scope : scopes) {
            Integer offset = scope.get(name.lexeme());
            if (offset != null) {
                return offset.intValue();
            }
        }
        throw CompileException.at(name, "Variable '" + name.lexeme() + "' is not declared.");
    }

    private void beginScope() {
        scopes.push(new HashMap<String, Integer>());
    }

    private void endScope() {
        scopes.pop();
    }

    private int alignTo16(int value) {
        if (value == 0) {
            return 0;
        }
        int remainder = value % 16;
        return remainder == 0 ? value : value + (16 - remainder);
    }
}

final class CodeGenerator {
    private final int stackSize;
    private final StringBuilder out = new StringBuilder();
    private final RegisterAllocator registers = new RegisterAllocator();

    private int labelCounter;

    public CodeGenerator(int stackSize) {
        this.stackSize = stackSize;
    }

    public String generate(Program program) {
        out.append(".text\n");
        out.append(".globl main\n");
        out.append("main:\n");

        if (stackSize > 0) {
            emitAdjustSp(-stackSize);
        }

        for (Stmt statement : program.statements()) {
            emitStatement(statement);
        }

        if (stackSize > 0) {
            emitAdjustSp(stackSize);
        }

        emit("li a0, 0");
        emit("ret");
        return out.toString();
    }

    private void emitStatement(Stmt statement) {
        if (statement instanceof Stmt.Block) {
            Stmt.Block block = (Stmt.Block) statement;
            for (Stmt child : block.statements()) {
                emitStatement(child);
            }
            return;
        }
        if (statement instanceof Stmt.VarDecl) {
            emitVarDecl((Stmt.VarDecl) statement);
            return;
        }
        if (statement instanceof Stmt.Assignment) {
            emitAssignment((Stmt.Assignment) statement);
            return;
        }
        if (statement instanceof Stmt.ExpressionStmt) {
            String reg = emitExpression(((Stmt.ExpressionStmt) statement).expression());
            registers.release(reg);
            return;
        }
        if (statement instanceof Stmt.Println) {
            emitPrintln((Stmt.Println) statement);
            return;
        }
        if (statement instanceof Stmt.If) {
            emitIf((Stmt.If) statement);
            return;
        }
        if (statement instanceof Stmt.While) {
            emitWhile((Stmt.While) statement);
            return;
        }
        if (statement instanceof Stmt.For) {
            emitFor((Stmt.For) statement);
            return;
        }

        throw CompileException.at(statement.token(), "Unsupported statement for code generation.");
    }

    private void emitVarDecl(Stmt.VarDecl declaration) {
        if (declaration.initializer() == null) {
            emitStore("x0", declaration.offset());
            return;
        }

        String reg = emitExpression(declaration.initializer());
        emitStore(reg, declaration.offset());
        registers.release(reg);
    }

    private void emitAssignment(Stmt.Assignment assignment) {
        String reg = emitExpression(assignment.value());
        emitStore(reg, assignment.offset());
        registers.release(reg);
    }

    private void emitPrintln(Stmt.Println println) {
        if (println.value() != null) {
            String reg = emitExpression(println.value());
            emitPrintInt(reg);
            registers.release(reg);
        }
        emitPrintCharImmediate('\n');
    }

    private void emitIf(Stmt.If ifStatement) {
        String elseLabel = newLabel("else");
        String endLabel = newLabel("endif");

        String conditionReg = emitExpression(ifStatement.condition());
        emit("beqz " + conditionReg + ", " + elseLabel);
        registers.release(conditionReg);

        emitStatement(ifStatement.thenBranch());

        if (ifStatement.elseBranch() != null) {
            emit("j " + endLabel);
            emitLabel(elseLabel);
            emitStatement(ifStatement.elseBranch());
            emitLabel(endLabel);
        } else {
            emitLabel(elseLabel);
        }
    }

    private void emitWhile(Stmt.While whileStatement) {
        String startLabel = newLabel("while_start");
        String endLabel = newLabel("while_end");

        emitLabel(startLabel);
        String conditionReg = emitExpression(whileStatement.condition());
        emit("beqz " + conditionReg + ", " + endLabel);
        registers.release(conditionReg);

        emitStatement(whileStatement.body());
        emit("j " + startLabel);
        emitLabel(endLabel);
    }

    private void emitFor(Stmt.For forStatement) {
        if (forStatement.initializer() != null) {
            emitForClause(forStatement.initializer());
        }

        String startLabel = newLabel("for_start");
        String endLabel = newLabel("for_end");

        emitLabel(startLabel);
        if (forStatement.condition() != null) {
            String conditionReg = emitExpression(forStatement.condition());
            emit("beqz " + conditionReg + ", " + endLabel);
            registers.release(conditionReg);
        }

        emitStatement(forStatement.body());

        if (forStatement.update() != null) {
            emitForClause(forStatement.update());
        }

        emit("j " + startLabel);
        emitLabel(endLabel);
    }

    private void emitForClause(Stmt clause) {
        if (clause instanceof Stmt.VarDecl) {
            emitVarDecl((Stmt.VarDecl) clause);
            return;
        }
        if (clause instanceof Stmt.Assignment) {
            emitAssignment((Stmt.Assignment) clause);
            return;
        }
        if (clause instanceof Stmt.ExpressionStmt) {
            String reg = emitExpression(((Stmt.ExpressionStmt) clause).expression());
            registers.release(reg);
            return;
        }
        if (clause instanceof Stmt.Println) {
            emitPrintln((Stmt.Println) clause);
            return;
        }

        throw CompileException.at(clause.token(), "For initializer/update must be declaration, assignment, or expression.");
    }

    private String emitExpression(Expr expression) {
        if (expression instanceof Expr.Literal) {
            Expr.Literal literal = (Expr.Literal) expression;
            String reg = registers.acquire(literal.token());
            emit("li " + reg + ", " + literal.value());
            return reg;
        }
        if (expression instanceof Expr.Variable) {
            Expr.Variable variable = (Expr.Variable) expression;
            String reg = registers.acquire(variable.name());
            emitLoad(reg, variable.offset());
            return reg;
        }
        if (expression instanceof Expr.Grouping) {
            return emitExpression(((Expr.Grouping) expression).expression());
        }
        if (expression instanceof Expr.Unary) {
            Expr.Unary unary = (Expr.Unary) expression;
            String reg = emitExpression(unary.right());
            if (unary.operator().type() == TokenType.MINUS) {
                emit("neg " + reg + ", " + reg);
            } else if (unary.operator().type() == TokenType.BANG) {
                emit("seqz " + reg + ", " + reg);
            } else {
                throw CompileException.at(unary.operator(), "Unsupported unary operator '" + unary.operator().lexeme() + "'.");
            }
            return reg;
        }
        if (expression instanceof Expr.Binary) {
            Expr.Binary binary = (Expr.Binary) expression;
            String left = emitExpression(binary.left());
            String right = emitExpression(binary.right());
            emitBinary(left, right, binary.operator());
            registers.release(right);
            return left;
        }

        throw CompileException.at(expression.token(), "Unsupported expression for code generation.");
    }

    private void emitBinary(String left, String right, Token operator) {
        switch (operator.type()) {
            case PLUS:
                emit("add " + left + ", " + left + ", " + right);
                return;
            case MINUS:
                emit("sub " + left + ", " + left + ", " + right);
                return;
            case STAR:
                emit("mul " + left + ", " + left + ", " + right);
                return;
            case SLASH:
                emit("div " + left + ", " + left + ", " + right);
                return;
            case PERCENT:
                emit("rem " + left + ", " + left + ", " + right);
                return;
            case LESS:
                emit("slt " + left + ", " + left + ", " + right);
                return;
            case GREATER:
                emit("slt " + left + ", " + right + ", " + left);
                return;
            case LESS_EQUAL:
                emit("slt " + left + ", " + right + ", " + left);
                emit("xori " + left + ", " + left + ", 1");
                return;
            case GREATER_EQUAL:
                emit("slt " + left + ", " + left + ", " + right);
                emit("xori " + left + ", " + left + ", 1");
                return;
            case EQUAL_EQUAL:
                emit("sub " + left + ", " + left + ", " + right);
                emit("seqz " + left + ", " + left);
                return;
            case BANG_EQUAL:
                emit("sub " + left + ", " + left + ", " + right);
                emit("snez " + left + ", " + left);
                return;
            case AND_AND:
                emit("snez " + left + ", " + left);
                emit("snez " + right + ", " + right);
                emit("and " + left + ", " + left + ", " + right);
                return;
            case OR_OR:
                emit("or " + left + ", " + left + ", " + right);
                emit("snez " + left + ", " + left);
                return;
            default:
                throw CompileException.at(operator, "Unsupported binary operator '" + operator.lexeme() + "'.");
        }
    }

    private void emitPrintInt(String sourceReg) {
        String minIntLabel = newLabel("print_min_int");
        String nonNegativeLabel = newLabel("print_non_negative");
        String findDivisorLabel = newLabel("print_find_divisor");
        String emitDigitsLabel = newLabel("print_emit_digits");
        String doneLabel = newLabel("print_done");

        emit("mv t6, " + sourceReg);
        emit("li t0, -2147483648");
        emit("beq t6, t0, " + minIntLabel);
        emit("bge t6, x0, " + nonNegativeLabel);
        emitPrintCharImmediate('-');
        emit("neg t6, t6");

        emitLabel(nonNegativeLabel);
        emit("li t0, 10");
        emit("li t1, 1");

        emitLabel(findDivisorLabel);
        emit("div t2, t6, t1");
        emit("blt t2, t0, " + emitDigitsLabel);
        emit("mul t1, t1, t0");
        emit("j " + findDivisorLabel);

        emitLabel(emitDigitsLabel);
        emit("div t2, t6, t1");
        emit("addi a0, t2, 48");
        emitPrintCharFromA0();
        emit("rem t6, t6, t1");
        emit("div t1, t1, t0");
        emit("bnez t1, " + emitDigitsLabel);
        emit("j " + doneLabel);

        emitLabel(minIntLabel);
        emitPrintString("-2147483648");

        emitLabel(doneLabel);
    }

    private void emitPrintString(String text) {
        for (int index = 0; index < text.length(); index++) {
            emitPrintCharImmediate(text.charAt(index));
        }
    }

    private void emitPrintCharImmediate(char character) {
        emit("li a0, " + (int) character);
        emitPrintCharFromA0();
    }

    private void emitPrintCharFromA0() {
        emit("li a7, 11");
        emit("ecall");
    }

    private void emitLoad(String destinationReg, int offset) {
        if (fitsSigned12(offset)) {
            emit("lw " + destinationReg + ", " + offset + "(sp)");
            return;
        }
        emit("li t6, " + offset);
        emit("add t6, sp, t6");
        emit("lw " + destinationReg + ", 0(t6)");
    }

    private void emitStore(String sourceReg, int offset) {
        if (fitsSigned12(offset)) {
            emit("sw " + sourceReg + ", " + offset + "(sp)");
            return;
        }
        emit("li t6, " + offset);
        emit("add t6, sp, t6");
        emit("sw " + sourceReg + ", 0(t6)");
    }

    private void emitAdjustSp(int delta) {
        if (fitsSigned12(delta)) {
            emit("addi sp, sp, " + delta);
            return;
        }
        emit("li t6, " + delta);
        emit("add sp, sp, t6");
    }

    private boolean fitsSigned12(int value) {
        return value >= -2048 && value <= 2047;
    }

    private String newLabel(String base) {
        String label = base + "_" + labelCounter;
        labelCounter++;
        return label;
    }

    private void emitLabel(String label) {
        out.append(label).append(":\n");
    }

    private void emit(String instruction) {
        out.append("    ").append(instruction).append("\n");
    }
}

final class JavaMainExtractor {
    private JavaMainExtractor() {
    }

    public static String extractMainBodyOrOriginal(String source) {
        int mainNameIndex = findMainDeclaration(source);
        if (mainNameIndex < 0) {
            return source;
        }

        int paramsOpen = skipWhitespaceAndComments(source, mainNameIndex + "main".length());
        if (paramsOpen >= source.length() || source.charAt(paramsOpen) != '(') {
            return source;
        }

        int paramsClose = findMatching(source, paramsOpen, '(', ')');
        if (paramsClose < 0) {
            return source;
        }

        int bodyOpen = findMethodBodyOpen(source, paramsClose + 1);
        if (bodyOpen < 0 || bodyOpen >= source.length() || source.charAt(bodyOpen) != '{') {
            return source;
        }

        int bodyClose = findMatching(source, bodyOpen, '{', '}');
        if (bodyClose < 0) {
            return source;
        }

        return source.substring(bodyOpen + 1, bodyClose);
    }

    private static int findMainDeclaration(String source) {
        String previousWord = null;
        int index = 0;
        while (index < source.length()) {
            char c = source.charAt(index);

            if (Character.isWhitespace(c)) {
                index++;
                continue;
            }
            if (c == '/' && index + 1 < source.length()) {
                char next = source.charAt(index + 1);
                if (next == '/') {
                    index = skipLineComment(source, index);
                    continue;
                }
                if (next == '*') {
                    index = skipBlockComment(source, index);
                    continue;
                }
            }
            if (c == '"' || c == '\'') {
                index = skipQuoted(source, index, c);
                continue;
            }
            if (isIdentifierStart(c)) {
                int start = index;
                index++;
                while (index < source.length() && isIdentifierPart(source.charAt(index))) {
                    index++;
                }
                String word = source.substring(start, index);
                if ("main".equals(word) && "void".equals(previousWord)) {
                    return start;
                }
                previousWord = word;
                continue;
            }

            index++;
        }
        return -1;
    }

    private static int findMethodBodyOpen(String source, int index) {
        int current = skipWhitespaceAndComments(source, index);
        if (!startsWithWord(source, current, "throws")) {
            return current;
        }

        current += "throws".length();
        while (current < source.length()) {
            current = skipWhitespaceAndComments(source, current);
            if (current >= source.length()) {
                return -1;
            }

            char c = source.charAt(current);
            if (c == '{') {
                return current;
            }
            if (c == ',') {
                current++;
                continue;
            }
            if (isIdentifierStart(c)) {
                current++;
                while (current < source.length()) {
                    char part = source.charAt(current);
                    if (isIdentifierPart(part) || part == '.') {
                        current++;
                    } else {
                        break;
                    }
                }
                continue;
            }
            return -1;
        }

        return -1;
    }

    private static int findMatching(String source, int openIndex, char openChar, char closeChar) {
        int depth = 0;
        int index = openIndex;
        while (index < source.length()) {
            char c = source.charAt(index);

            if (c == '/' && index + 1 < source.length()) {
                char next = source.charAt(index + 1);
                if (next == '/') {
                    index = skipLineComment(source, index);
                    continue;
                }
                if (next == '*') {
                    index = skipBlockComment(source, index);
                    continue;
                }
            }
            if (c == '"' || c == '\'') {
                index = skipQuoted(source, index, c);
                continue;
            }

            if (c == openChar) {
                depth++;
            } else if (c == closeChar) {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
            index++;
        }
        return -1;
    }

    private static int skipWhitespaceAndComments(String source, int index) {
        int current = index;
        while (current < source.length()) {
            char c = source.charAt(current);
            if (Character.isWhitespace(c)) {
                current++;
                continue;
            }
            if (c == '/' && current + 1 < source.length()) {
                char next = source.charAt(current + 1);
                if (next == '/') {
                    current = skipLineComment(source, current);
                    continue;
                }
                if (next == '*') {
                    current = skipBlockComment(source, current);
                    continue;
                }
            }
            break;
        }
        return current;
    }

    private static int skipLineComment(String source, int index) {
        int current = index + 2;
        while (current < source.length() && source.charAt(current) != '\n') {
            current++;
        }
        return current;
    }

    private static int skipBlockComment(String source, int index) {
        int current = index + 2;
        while (current + 1 < source.length()) {
            if (source.charAt(current) == '*' && source.charAt(current + 1) == '/') {
                return current + 2;
            }
            current++;
        }
        return source.length();
    }

    private static int skipQuoted(String source, int index, char quote) {
        int current = index + 1;
        while (current < source.length()) {
            char c = source.charAt(current);
            if (c == '\\') {
                current += 2;
                continue;
            }
            if (c == quote) {
                return current + 1;
            }
            current++;
        }
        return source.length();
    }

    private static boolean startsWithWord(String source, int index, String word) {
        int end = index + word.length();
        if (index < 0 || end > source.length()) {
            return false;
        }
        if (!source.regionMatches(index, word, 0, word.length())) {
            return false;
        }
        if (index > 0 && isIdentifierPart(source.charAt(index - 1))) {
            return false;
        }
        return end >= source.length() || !isIdentifierPart(source.charAt(end));
    }

    private static boolean isIdentifierStart(char c) {
        return (c >= 'a' && c <= 'z')
            || (c >= 'A' && c <= 'Z')
            || c == '_'
            || c == '$';
    }

    private static boolean isIdentifierPart(char c) {
        return isIdentifierStart(c) || (c >= '0' && c <= '9');
    }
}


final class Translator {
    private Translator() {
    }

    public static String translate(String source) {
        String normalizedSource = JavaMainExtractor.extractMainBodyOrOriginal(source);

        Lexer lexer = new Lexer(normalizedSource);
        List<Token> tokens = lexer.lex();

        Parser parser = new Parser(tokens);
        Program program = parser.parseProgram();

        Resolver resolver = new Resolver();
        int stackSize = resolver.resolve(program);

        CodeGenerator generator = new CodeGenerator(stackSize);
        return generator.generate(program);
    }
}
