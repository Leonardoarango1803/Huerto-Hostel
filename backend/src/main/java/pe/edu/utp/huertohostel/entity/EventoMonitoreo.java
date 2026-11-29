package pe.edu.utp.huertohostel.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Un evento se abre cuando una metrica cruza su umbral y se cierra cuando vuelve a la normalidad.
 * El historial es lo que hace que MTTD, MTTR y disponibilidad sean medidos y no estimados.
 */
@Entity
@Table(name = "evento_monitoreo")
public class EventoMonitoreo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_evento")
    private Integer idEvento;

    @Column(name = "metrica")
    private String metrica;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "severidad", columnDefinition = "severidad_evento_enum")
    private SeveridadEvento severidad;

    @Column(name = "valor", precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(name = "umbral", precision = 12, scale = 2)
    private BigDecimal umbral;

    @Column(name = "mensaje")
    private String mensaje;

    /** Revision anterior: la falla empezo en algun punto entre ese instante y la deteccion. */
    @Column(name = "inicio_estimado")
    private LocalDateTime inicioEstimado;

    @Column(name = "detectado_en")
    private LocalDateTime detectadoEn;

    @Column(name = "resuelto_en")
    private LocalDateTime resueltoEn;

    public EventoMonitoreo() {}

    public Integer getIdEvento() { return idEvento; }
    public void setIdEvento(Integer idEvento) { this.idEvento = idEvento; }

    public String getMetrica() { return metrica; }
    public void setMetrica(String metrica) { this.metrica = metrica; }

    public SeveridadEvento getSeveridad() { return severidad; }
    public void setSeveridad(SeveridadEvento severidad) { this.severidad = severidad; }

    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }

    public BigDecimal getUmbral() { return umbral; }
    public void setUmbral(BigDecimal umbral) { this.umbral = umbral; }

    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }

    public LocalDateTime getInicioEstimado() { return inicioEstimado; }
    public void setInicioEstimado(LocalDateTime inicioEstimado) { this.inicioEstimado = inicioEstimado; }

    public LocalDateTime getDetectadoEn() { return detectadoEn; }
    public void setDetectadoEn(LocalDateTime detectadoEn) { this.detectadoEn = detectadoEn; }

    public LocalDateTime getResueltoEn() { return resueltoEn; }
    public void setResueltoEn(LocalDateTime resueltoEn) { this.resueltoEn = resueltoEn; }

    /** Minutos desde que la falla pudo empezar hasta que el monitoreo la vio. */
    public long minutosDeteccion() {
        if (inicioEstimado == null || detectadoEn == null) return 0;
        return java.time.Duration.between(inicioEstimado, detectadoEn).toMinutes();
    }

    /** Minutos desde la deteccion hasta que el servicio se recupero. Null si sigue abierto. */
    public Long minutosRecuperacion() {
        if (detectadoEn == null || resueltoEn == null) return null;
        return java.time.Duration.between(detectadoEn, resueltoEn).toMinutes();
    }
}
