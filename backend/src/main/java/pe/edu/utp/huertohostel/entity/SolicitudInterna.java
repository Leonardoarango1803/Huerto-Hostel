package pe.edu.utp.huertohostel.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * Una peticion del PERSONAL que necesita autorizacion del administrador: la mesa de ayuda interna.
 *
 * <p>No confundir con {@link SolicitudServicio}, que es el canal del HUESPED, ni con los incidentes
 * del servicio, que viven en GitHub Issues. Aqui solo entra lo que un trabajador no puede hacer con
 * su propio rol y tiene que pedir.
 *
 * <p>Una solicitud aprobada <strong>no ejecuta nada</strong>: deja constancia de que se autorizo.
 * La operacion se hace despues en su modulo, con sus propias guardas.
 */
@Entity
@Table(name = "solicitud_interna")
public class SolicitudInterna {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_solicitud_interna")
    private Integer idSolicitudInterna;

    /** Codigo visible del ticket (MDA-000012). Lo calcula la base a partir del id. */
    @Generated(event = EventType.INSERT)
    @Column(name = "codigo", insertable = false, updatable = false)
    private String codigo;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "tipo", columnDefinition = "tipo_solicitud_interna_enum")
    private TipoSolicitudInterna tipo;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "prioridad", columnDefinition = "prioridad_solicitud_enum")
    private PrioridadSolicitud prioridad;

    @Column(name = "asunto")
    private String asunto;

    @Column(name = "justificacion")
    private String justificacion;

    @Column(name = "referencia")
    private String referencia;

    @Column(name = "monto", precision = 10, scale = 2)
    private BigDecimal monto;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "estado", columnDefinition = "estado_solicitud_interna_enum")
    private EstadoSolicitudInterna estado;

    @ManyToOne
    @JoinColumn(name = "id_empleado_solicita")
    private Empleado empleadoSolicita;

    @ManyToOne
    @JoinColumn(name = "id_empleado_resuelve")
    private Empleado empleadoResuelve;

    @Column(name = "comentario_resolucion")
    private String comentarioResolucion;

    @Column(name = "fecha_solicitud")
    private LocalDateTime fechaSolicitud;

    /** Cuando el administrador aprobo o rechazo. Con esto se mide el tiempo de respuesta. */
    @Column(name = "fecha_resolucion")
    private LocalDateTime fechaResolucion;

    /** Cuando el ciclo se cerro: se ejecuto la operacion, o quien la pidio la retiro. */
    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;

    public SolicitudInterna() {}

    public Integer getIdSolicitudInterna() { return idSolicitudInterna; }
    public void setIdSolicitudInterna(Integer id) { this.idSolicitudInterna = id; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public TipoSolicitudInterna getTipo() { return tipo; }
    public void setTipo(TipoSolicitudInterna tipo) { this.tipo = tipo; }
    public PrioridadSolicitud getPrioridad() { return prioridad; }
    public void setPrioridad(PrioridadSolicitud prioridad) { this.prioridad = prioridad; }
    public String getAsunto() { return asunto; }
    public void setAsunto(String asunto) { this.asunto = asunto; }
    public String getJustificacion() { return justificacion; }
    public void setJustificacion(String justificacion) { this.justificacion = justificacion; }
    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }
    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }
    public EstadoSolicitudInterna getEstado() { return estado; }
    public void setEstado(EstadoSolicitudInterna estado) { this.estado = estado; }
    public Empleado getEmpleadoSolicita() { return empleadoSolicita; }
    public void setEmpleadoSolicita(Empleado e) { this.empleadoSolicita = e; }
    public Empleado getEmpleadoResuelve() { return empleadoResuelve; }
    public void setEmpleadoResuelve(Empleado e) { this.empleadoResuelve = e; }
    public String getComentarioResolucion() { return comentarioResolucion; }
    public void setComentarioResolucion(String c) { this.comentarioResolucion = c; }
    public LocalDateTime getFechaSolicitud() { return fechaSolicitud; }
    public void setFechaSolicitud(LocalDateTime f) { this.fechaSolicitud = f; }
    public LocalDateTime getFechaResolucion() { return fechaResolucion; }
    public void setFechaResolucion(LocalDateTime f) { this.fechaResolucion = f; }
    public LocalDateTime getFechaCierre() { return fechaCierre; }
    public void setFechaCierre(LocalDateTime f) { this.fechaCierre = f; }
}
