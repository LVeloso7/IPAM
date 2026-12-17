package com.projeto.ipam;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.projeto.ipam.dominio.DominioService;
import com.projeto.ipam.ip.EnderecoIpResponse;
import com.projeto.ipam.ip.EnderecoIpService;
import com.projeto.ipam.seguranca.Perfil;
import com.projeto.ipam.subrede.SubRedeResponse;
import com.projeto.ipam.subrede.SubRedeService;
import com.projeto.ipam.usuario.Usuario;
import com.projeto.ipam.usuario.UsuarioRepository;
import com.projeto.ipam.usuario.UsuarioService;
import com.projeto.ipam.vrf.VrfService;

// Base de todos os testes de integração: aplicação completa, banco real em contêiner
// e credenciais próprias, independentes do .env da máquina.
@SpringBootTest(properties = {
        "DB_PASSWORD=nao-usada-nos-testes",
        "IPAM_DEV_USER=teste",
        "IPAM_DEV_PASSWORD=senha-de-teste",
        "ipam.fortianalyzer.habilitado=false",
        "IPAM_ADMIN_INICIAL=teste"

})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class TesteIntegracao {

    protected static final String USUARIO = "teste";

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected VrfService vrfService;
    @Autowired
    protected DominioService dominioService;
    @Autowired
    protected SubRedeService subRedeService;
    @Autowired
    protected EnderecoIpService enderecoIpService;
    @Autowired
    protected UsuarioRepository usuarioRepository;
    @Autowired
    protected UsuarioService usuarioService;

    // Cada teste começa com o banco vazio.
    @BeforeEach
    void limparBanco() {
        jdbc.execute("""
                TRUNCATE atividade_ip, coleta_atividade, auditoria_exclusao, auditoria_alteracao, auditoria_acesso, usuario,
                endereco_ip, sub_rede, vlan, vlan_padrao, dominio, vrf
                """);
    }

    protected Long usuario(String login, Perfil perfil) {
        return usuarioRepository.save(new Usuario(login, perfil)).getId();
    }

    // Atalhos para montar os dados de cada cenário.

    protected Long vrf(String nome) {
        return vrfService.criar(nome, null, null).getId();
    }

    protected Long dominio(String nome) {
        return dominioService.criar(nome, null).getId();
    }

    protected SubRedeResponse subRede(Long vrfId, Long dominioId, String cidr) {
        return subRedeService.criar(vrfId, dominioId, cidr, null, null, USUARIO);
    }

    protected EnderecoIpResponse ip(Long vrfId, String endereco) {
        return enderecoIpService.criar(vrfId, endereco, null, null, null, null, null, null, USUARIO);
    }

}