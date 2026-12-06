package pe.edu.utp.huertohostel.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Constancia de un pago anulado: lo que era, en que turno de caja entro, quien lo registro,
 * quien lo anulo y por que. El pago original se borra para que el saldo del huesped deje de
 * contarlo; esta fila es lo unico que queda y es la que se le ensena al auditor.
 */
@Entity
@Table(name = "pago_anulado")
public class PagoAnulado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_anulacion")
    private Integer idAnulacion;

    @Column(name = "id_pago_original")
    private Integer idPagoOriginal;

    @ManyToOne
    @JoinColumn(name = "id_reserva")
    private Reserva reserva;

    @ManyToOne
    @JoinColumn(name = "id_estadia")
    private Estadia estadia;

    @Column(name = "monto", precision = 10, scale = 2)
    private BigDecimal monto;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "metodo_pago", columnDefinition = "metodo_pago_enum")
    private MetodoPago metodoPago;

    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "concepto", columnDefinition = "concepto_pago_enum")
    private ConceptoPago concepto;

    @Column(name = "num_transaccion_comprobante")
    private String numTransaccionComprobante;

    @Column(name = "fecha_pago_original")
    private LocalDateTime fechaPagoOriginal;

    @ManyToOne
    @JoinColumn(name = "id_turno_caja")
    private TurnoCaja turnoCaja;

    @ManyToOne
    @JoinColumn(name = "id_empleado_registra")
    private Empleado empleadoRegistra;

    @ManyToOne
    @JoinColumn(name = "id_empleado_anula")
    private Empleado empleadoAnula;

    @Column(name = "motivo")
    private String motivo;

    @Column(name = "fecha_anulacion")
    private LocalDateTime fechaAnulacion;

    public PagoAnulado() {}

    public Integer getIdAnulacion() { return idAnulacion; }
    public void setIdAnulacion(Integer idAnulacion) { this.idAnulacion = idAnulacion; }
    public Integer getIdPagoOriginal() { return idPagoOriginal; }
    public void setIdPagoOriginal(Integer idPagoOriginal) { this.idPagoOriginal = idPagoOriginal; }
    public Reserva getReserva() { return reserva; }
    public void setReserva(Reserva reserva) { this.reserva = reserva; }
    public Estadia getEstadia() { return estadia; }
    public void setEstadia(Estadia estadia) { this.estadia = estadia; }
    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }
    public MetodoPago getMetodoPago() { return metodoPago; }
    public void setMetodoPago(MetodoPago metodoPago) { this.metodoPago = metodoPago; }
    public ConceptoPago getConcepto() { return concepto; }
    public void setConcepto(ConceptoPago concepto) { this.concepto = concepto; }
    public String getNumTransaccionComprobante() { return numTransaccionComprobante; }
    public void setNumTransaccionComprobante(String n) { this.numTransaccionComprobante = n; }
    public LocalDateTime getFechaPagoOriginal() { return fechaPagoOriginal; }
    public void setFechaPagoOriginal(LocalDateTime f) { this.fechaPagoOriginal = f; }
    public TurnoCaja getTurnoCaja() { return turnoCaja; }
    public void setTurnoCaja(TurnoCaja turnoCaja) { this.turnoCaja = turnoCaja; }
    public Empleado getEmpleadoRegistra() { return empleadoRegistra; }
    public void setEmpleadoRegistra(Empleado e) { this.empleadoRegistra = e; }
    public Empleado getEmpleadoAnula() { return empleadoAnula; }
    public void setEmpleadoAnula(Empleado e) { this.empleadoAnula = e; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public LocalDateTime getFechaAnulacion() { return fechaAnulacion; }
    public void setFechaAnulacion(LocalDateTime f) { this.fechaAnulacion = f; }
}
