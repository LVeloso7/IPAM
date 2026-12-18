package com.projeto.ipam.usuario;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.DadoInvalidoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.seguranca.Perfil;

@Service
@Transactional(readOnly = true)
public class UsuarioService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);
    private static final String SISTEMA = "sistema";

    // E-mail corporativo, já normalizado em minúsculas. O domínio é conferido à
    // parte.
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9][a-z0-9._+-]{0,63}@([a-z0-9-]+\\.)+[a-z]{2,}");

    private final UsuarioRepository repository;
    private final RegistroAuditoriaRepository auditoriaRepository;
    private final String administradorInicial;
    private final Set<String> dominiosPermitidos;

    public UsuarioService(UsuarioRepository repository,
            RegistroAuditoriaRepository auditoriaRepository,
            @Value("${IPAM_ADMIN_INICIAL:}") String administradorInicial,
            @Value("${ipam.usuarios.dominios-permitidos:acocearense.com.br,sinobras.com.br}") List<String> dominios) {
        this.repository = repository;
        this.auditoriaRepository = auditoriaRepository;
        this.administradorInicial = normalizarLogin(administradorInicial);
        this.dominiosPermitidos = dominios.stream()
                .map(UsuarioService::normalizarLogin)
                .filter(d -> !d.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
    // ---------------------------------------------------------------
    // Usado a cada requisição autenticada
    // ---------------------------------------------------------------

    // O perfil vigente do usuário. Vazio quando ele não tem cadastro ou está
    // desativado: nos dois casos, o acesso é recusado.
    @Transactional
    public Optional<Perfil> perfilVigente(String loginAutenticado) {
        String login = normalizarLogin(loginAutenticado);
        Optional<Usuario> encontrado = repository.findByLogin(login)
                .or(() -> registrarAdministradorInicial(login));

        if (encontrado.isEmpty()) {
            log.warn("Acesso recusado: usuário autenticado sem cadastro no IPAM ({})", login);
            return Optional.empty();
        }
        Usuario usuario = encontrado.get();
        if (!usuario.isAtivo()) {
            return Optional.empty();
        }
        promoverSeAdministradorInicial(usuario);
        usuario.registrarAcesso(Instant.now());
        return Optional.of(usuario.getPerfil());
    }

    // ---------------------------------------------------------------
    // Consultas da tela de usuários
    // ---------------------------------------------------------------

    public List<UsuarioResponse> listar() {
        return repository.findAllByOrderByLoginAsc().stream().map(UsuarioResponse::de).toList();
    }

    public List<RegistroAuditoriaResponse> listarAuditoria() {
        return auditoriaRepository.findTop200ByOrderByOcorridoEmDescIdDesc().stream()
                .map(RegistroAuditoriaResponse::de)
                .toList();
    }

    // ---------------------------------------------------------------
    // Alterações feitas por um administrador
    // ---------------------------------------------------------------
    // A única forma de dar acesso a alguém: sem cadastro, ninguém entra.
    @Transactional
    public UsuarioResponse cadastrar(String emailInformado, Perfil perfil, String autor) {
        String email = normalizarLogin(emailInformado);
        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            throw new DadoInvalidoException("Informe um e-mail válido.");
        }
        String dominio = email.substring(email.indexOf('@') + 1);
        if (!dominiosPermitidos.contains(dominio)) {
            throw new DadoInvalidoException("Use um e-mail corporativo: "
                    + dominiosPermitidos.stream().sorted().map(d -> "@" + d).collect(Collectors.joining(" ou ")) + ".");
        }
        // INSERT ... ON CONFLICT DO NOTHING: dois cadastros simultâneos do mesmo e-mail
        // não quebram com erro de banco; o segundo recebe o conflito.
        if (repository.inserirSeAusente(email, perfil.name()) == 0) {
            throw new ConflitoException("Já existe um usuário com o e-mail " + email + ".");
        }
        Usuario usuario = repository.findByLogin(email).orElseThrow();
        auditar(autor, email, AcaoAuditoria.REGISTRO, null, perfil.name(), null);
        return UsuarioResponse.de(usuario);
    }

    @Transactional
    public UsuarioResponse alterarPerfil(Long id, Perfil novo, String motivo, String autor) {
        List<Usuario> administradores = repository.bloquearAdministradoresAtivos();
        Usuario alvo = bloquear(id);

        garantirQueNaoEOProprio(alvo, autor);
        if (alvo.getPerfil() == novo) {
            throw new DadoInvalidoException(alvo.getLogin() + " já tem o perfil " + novo.name());
        }
        if (alvo.isAtivo() && alvo.getPerfil() == Perfil.ADMINISTRACAO) {
            garantirOutroAdministrador(alvo, administradores);
        }

        Perfil anterior = alvo.getPerfil();
        alvo.alterarPerfil(novo);
        auditar(autor, alvo.getLogin(), AcaoAuditoria.ALTERACAO_PERFIL, anterior.name(), novo.name(), motivo);
        return UsuarioResponse.de(alvo);
    }

    @Transactional
    public UsuarioResponse desativar(Long id, String motivo, String autor) {
        List<Usuario> administradores = repository.bloquearAdministradoresAtivos();
        Usuario alvo = bloquear(id);

        garantirQueNaoEOProprio(alvo, autor);
        if (!alvo.isAtivo()) {
            throw new DadoInvalidoException(alvo.getLogin() + " já está desativado");
        }
        if (alvo.getPerfil() == Perfil.ADMINISTRACAO) {
            garantirOutroAdministrador(alvo, administradores);
        }

        alvo.desativar();
        auditar(autor, alvo.getLogin(), AcaoAuditoria.DESATIVACAO, "ATIVO", "INATIVO", motivo);
        return UsuarioResponse.de(alvo);
    }

    @Transactional
    public UsuarioResponse reativar(Long id, String motivo, String autor) {
        Usuario alvo = bloquear(id);

        garantirQueNaoEOProprio(alvo, autor);
        if (alvo.isAtivo()) {
            throw new DadoInvalidoException(alvo.getLogin() + " já está ativo");
        }

        alvo.reativar();
        auditar(autor, alvo.getLogin(), AcaoAuditoria.REATIVACAO, "INATIVO", "ATIVO", motivo);
        return UsuarioResponse.de(alvo);
    }

    // ---------------------------------------------------------------
    // Regras
    // ---------------------------------------------------------------

    private void garantirQueNaoEOProprio(Usuario alvo, String autor) {
        if (alvo.getLogin().equals(normalizarLogin(autor))) {
            throw new ConflitoException("Você não pode alterar o seu próprio acesso. "
                    + "Peça a outro administrador.");
        }
    }

    private void garantirOutroAdministrador(Usuario alvo, List<Usuario> administradoresAtivos) {
        boolean existeOutro = administradoresAtivos.stream()
                .anyMatch(admin -> !admin.getId().equals(alvo.getId()));
        if (!existeOutro) {
            throw new ConflitoException(alvo.getLogin() + " é o único administrador ativo. "
                    + "Promova outro usuário a Administração antes.");
        }
    }

    /*
     * Sem cadastro, ninguém entra. A única exceção é o administrador inicial da
     * configuração, e só enquanto não existe nenhum administrador ativo
     * (instalação nova ou emergência). A promoção em si continua no
     * promoverSeAdministradorInicial, auditada como antes.
     */
    private Optional<Usuario> registrarAdministradorInicial(String login) {
        if (administradorInicial.isEmpty()
                || !login.equals(administradorInicial)
                || repository.existsByPerfilAndAtivoTrue(Perfil.ADMINISTRACAO)) {
            return Optional.empty();
        }
        int criados = repository.inserirSeAusente(login, Perfil.LEITURA.name());
        Usuario usuario = repository.findByLogin(login).orElseThrow();
        if (criados == 1) {
            auditar(SISTEMA, login, AcaoAuditoria.REGISTRO, null, Perfil.LEITURA.name(),
                    "Administrador inicial da configuração");
        }
        return Optional.of(usuario);
    }

    // Chave de emergência: só age quando não existe nenhum administrador ativo.
    private void promoverSeAdministradorInicial(Usuario usuario) {
        if (administradorInicial.isEmpty()
                || !usuario.getLogin().equals(administradorInicial)
                || usuario.getPerfil() == Perfil.ADMINISTRACAO
                || repository.existsByPerfilAndAtivoTrue(Perfil.ADMINISTRACAO)) {
            return;
        }
        Perfil anterior = usuario.getPerfil();
        usuario.alterarPerfil(Perfil.ADMINISTRACAO);
        auditar(SISTEMA, usuario.getLogin(), AcaoAuditoria.PROMOCAO_INICIAL, anterior.name(),
                Perfil.ADMINISTRACAO.name(), "Nenhum administrador ativo; administrador inicial da configuração");
        log.warn("Usuário {} promovido a administrador por não haver nenhum administrador ativo",
                usuario.getLogin());
    }

    private void auditar(String autor, String alvo, AcaoAuditoria acao,
            String anterior, String novo, String motivo) {
        auditoriaRepository.save(new RegistroAuditoria(
                normalizarLogin(autor), alvo, acao, anterior, novo, Textos.normalizar(motivo)));
        // O motivo fica fora do log: é texto livre, e não deve ir para onde pode ser
        // mal interpretado.
        log.info("AUDITORIA_ACESSO acao={} autor={} alvo={} anterior={} novo={}",
                acao, normalizarLogin(autor), alvo, anterior, novo);
    }

    private Usuario bloquear(Long id) {
        return repository.bloquearPorId(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário " + id + " não encontrado"));
    }

    private static String normalizarLogin(String login) {
        return login == null ? "" : login.strip().toLowerCase(Locale.ROOT);
    }
}