package com.example.game.sim

import com.example.data.CarSpec
import com.example.game.world.CityWorld
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class DrivingInputs(
    val throttle: Float = 0f,       // 0..1
    val brake: Float = 0f,          // 0..1
    val steer: Float = 0f,          // -1 (left) .. +1 (right)
    val stickY: Float = 0f,         // -1 (backward/down) .. +1 (forward/up)
    val stickSpin: Float = 0f,      // circular stick rotation velocity (rad/s)
    val handbrake: Boolean = false,
    val nitro: Boolean = false,
    val flyThruster: Boolean = false
)

data class SkidMark(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    var alpha: Float
)

data class Particle(
    var x: Float,
    var y: Float,
    var alt: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var radius: Float,
    var life: Float,
    var maxLife: Float,
    val kind: ParticleKind
)

enum class ParticleKind {
    TIRE_SMOKE,
    NITRO_FLAME,
    SPARK,
    COLD_GAS
}

/**
 * Realistic 3D rigid-body + true vector-thrust SpaceX rocket flight + unlimited speed/altitude +
 * stunt ramp launch + persistent 3D smoke trails driving physics engine.
 */
class DrivingPhysics {
    var x: Float = 0f
    var y: Float = CityWorld.LANE_INNER_OFFSET
    var altitudeMeters: Float = 0f        // unlimited 3D height above ground!
    var verticalVelMs: Float = 0f
    var heading: Float = 0f               // radians, 0 = East (+X)
    var vx: Float = 0f
    var vy: Float = 0f
    var angularVel: Float = 0f
    var steerVisualAngle: Float = 0f      // front wheel angle for renderer
    var wheelSpinRad: Float = 0f          // cumulative 3D wheel rotation
    var bodyPitchRad: Float = 0f          // nose up (+) / nose down (-) around local Z
    var bodyRollRad: Float = 0f           // bank right (+) / bank left (-) around local X
    private var airPitchVel: Float = 0f
    private var airRollVel: Float = 0f

    var speedMs: Float = 0f
    var forwardSpeedMs: Float = 0f
    var lateralSpeedMs: Float = 0f
    var speedKmh: Float = 0f
    var rpm: Float = 900f
    var rpmFraction: Float = 0.08f
    var gear: Int = 1                     // -1 = R, 0 = N, 1..6
    var nitroCharge: Float = 1f           // 0..1
    var isNitroActive: Boolean = false
    var isBraking: Boolean = false
    var isReversing: Boolean = false

    // SpaceX COPV Cold-Gas Thrusters (Tesla Roadster SpaceX)
    var thrusterGas: Float = 1f           // 0..1 pressure remaining in COPV cylinders
    var isFlightThrusterActive: Boolean = false
    var isThrusterRecharging: Boolean = false
    private var thrusterCooldownLocked: Boolean = false

    // Drift telemetry
    var slipRatio: Float = 0f             // 0..1 tire screech / smoke intensity
    var isDrifting: Boolean = false
    var currentDriftPoints: Float = 0f
    var driftMultiplier: Float = 1f
    private var driftEndGraceSec: Float = 0f
    var completedDriftScore: Int = 0

    // Camera shake & collision feedback
    var impactIntensity: Float = 0f
    var distanceTraveledMeters: Float = 0f

    // Visual effects pools (generous capacity for lingering volumetric rocket smoke trails!)
    val skidMarks = ArrayDeque<SkidMark>(260)
    val particles = ArrayList<Particle>(480)

    private var prevRearLeftX = Float.NaN
    private var prevRearLeftY = Float.NaN
    private var prevRearRightX = Float.NaN
    private var prevRearRightY = Float.NaN
    private var particleAccum = 0f
    private var particleJitterCounter = 0

    fun resetAt(nx: Float, ny: Float, newHeading: Float = 0f) {
        x = nx
        y = ny
        altitudeMeters = 0f
        verticalVelMs = 0f
        heading = newHeading
        vx = 0f
        vy = 0f
        angularVel = 0f
        speedMs = 0f
        forwardSpeedMs = 0f
        lateralSpeedMs = 0f
        speedKmh = 0f
        rpm = 900f
        gear = 0
        bodyPitchRad = 0f
        bodyRollRad = 0f
        airPitchVel = 0f
        airRollVel = 0f
        thrusterGas = 1f
        isFlightThrusterActive = false
        isThrusterRecharging = false
        thrusterCooldownLocked = false
        currentDriftPoints = 0f
        driftMultiplier = 1f
        isDrifting = false
        prevRearLeftX = Float.NaN
        skidMarks.clear()
        particles.clear()
    }

    fun step(
        dt: Float,
        inputs: DrivingInputs,
        car: CarSpec,
        world: CityWorld,
        isRainy: Boolean
    ) {
        impactIntensity = 0f
        completedDriftScore = 0

        val cosH = cos(heading)
        val sinH = sin(heading)
        val cosP = cos(bodyPitchRad)
        val sinP = sin(bodyPitchRad)
        val cosR = cos(bodyRollRad)
        val sinR = sin(bodyRollRad)

        // Exact 3D car orientation unit vectors matching OpenGL matrix order:
        // R_y(-heading) * R_z(bodyPitchRad) * R_x(bodyRollRad)
        // Local +X = car nose (Forward), Local +Y = car roof (Up), Local +Z = car right (Right)
        val fwdX = cosP * cosH
        val fwdAlt = sinP
        val fwdY = cosP * sinH

        val upX = -sinP * cosR * cosH - sinR * sinH
        val upAlt = cosP * cosR
        val upY = -sinP * cosR * sinH + sinR * cosH

        val rightX = sinP * sinR * cosH - cosR * sinH
        val rightAlt = -cosP * sinR
        val rightY = sinP * sinR * sinH + cosR * cosH

        val isAirborne = altitudeMeters > 0.42f
        val inPark = !isAirborne && world.isInParkGrass(x, y)
        val rainGripMult = if (isRainy && !isAirborne) 0.80f else 1.0f
        val surfaceGripMult = (if (inPark) 0.72f else 1.0f) * rainGripMult

        // SpaceX COPV Cold-Gas Flight Thrusters — TRUE 3D VECTOR THRUST (no altitude limit!)
        if (car.hasFlightThrusters) {
            val wantsFly = inputs.flyThruster && !thrusterCooldownLocked && thrusterGas > 0.01f
            isFlightThrusterActive = wantsFly
            if (wantsFly) {
                // Generous COPV gas capacity (~9 seconds continuous burn)
                thrusterGas = max(0f, thrusterGas - dt * 0.112f)
                isThrusterRecharging = false
                if (thrusterGas <= 0.01f) {
                    thrusterCooldownLocked = true
                }

                // 1) 4 Underside cold-gas nozzles exhaust along -carUp -> push car strictly along +carUp!
                //    Tilting forward accelerates you forward; banking left/right flies you left/right;
                //    upside-down blasts you straight toward the ground!
                val bellyThrustAccel = 45.5f
                vx += upX * bellyThrustAccel * dt
                vy += upY * bellyThrustAccel * dt
                verticalVelMs += upAlt * bellyThrustAccel * dt

                // 2) Twin rear SpaceX cold-gas rocket nozzles exhaust along -carFwd -> push strictly along +carFwd!
                //    Hold ГАЗ + ПОЛЁТ for full rear rocket acceleration; hold ТОРМОЗ for retro-braking!
                val rearThrustAccel = when {
                    inputs.brake > 0.2f -> -18.0f * inputs.brake
                    inputs.throttle > 0.1f -> 40.0f * inputs.throttle
                    else -> 8.5f
                }
                vx += fwdX * rearThrustAccel * dt
                vy += fwdY * rearThrustAccel * dt
                verticalVelMs += fwdAlt * rearThrustAccel * dt
            } else {
                // High-voltage electric compressor refills COPV gas cylinders automatically
                val rechargeRate = if (!isAirborne) 0.34f else 0.17f
                if (thrusterGas < 1f) {
                    thrusterGas = min(1f, thrusterGas + dt * rechargeRate)
                    isThrusterRecharging = true
                } else {
                    isThrusterRecharging = false
                }
                if (thrusterCooldownLocked && thrusterGas >= 0.12f) {
                    thrusterCooldownLocked = false
                }
            }
        } else {
            isFlightThrusterActive = false
            isThrusterRecharging = false
            thrusterGas = 1f
            thrusterCooldownLocked = false
        }

        // Nitro boost logic (unlimited speed, vectors along 3D nose when airborne!)
        isNitroActive = inputs.nitro && nitroCharge > 0.04f && (inputs.throttle > 0.05f || isAirborne || speedMs > 3f)
        if (isNitroActive) {
            nitroCharge = max(0f, nitroCharge - dt * 0.28f)
            val nitroAccel = car.acceleration * 1.45f
            if (isAirborne) {
                vx += fwdX * nitroAccel * dt
                vy += fwdY * nitroAccel * dt
                verticalVelMs += fwdAlt * nitroAccel * dt
            }
        } else {
            val driftBonus = if (isDrifting) 0.22f else 0.095f
            nitroCharge = min(1f, nitroCharge + dt * driftBonus)
        }

        // Smooth visual front wheel turn angle
        val targetWheelAngle = inputs.steer * 0.56f
        steerVisualAngle += (targetWheelAngle - steerVisualAngle) * min(1f, dt * 15f)

        isBraking = false
        isReversing = false

        if (!isAirborne) {
            // ================= GROUND DRIVING PHYSICS (UNLIMITED TOP SPEED!) =================
            var vFwd = vx * cosH + vy * sinH
            var vLat = -vx * sinH + vy * cosH

            val throttleForce = inputs.throttle * car.acceleration * (if (isNitroActive) 1.75f else 1.0f)
            val offroadMult = if (inPark) car.offroadRetention else 1.0f

            // No speed ceiling! Keep strong torque even past 500+ km/h so player can accelerate endlessly
            val highSpeedBoost = 1.0f + (abs(vFwd) / 140f).coerceAtMost(0.65f)
            if (inputs.throttle > 0.02f) {
                if (vFwd < -1.5f) {
                    vFwd += car.brakeDecel * dt
                    isBraking = true
                } else {
                    vFwd += throttleForce * offroadMult * highSpeedBoost * dt
                }
            }

            if (inputs.brake > 0.02f) {
                if (vFwd > 1.2f) {
                    vFwd = max(0f, vFwd - inputs.brake * car.brakeDecel * surfaceGripMult * dt)
                    isBraking = true
                } else {
                    vFwd -= inputs.brake * car.acceleration * 0.58f * dt
                    isReversing = true
                }
            }

            if (inputs.handbrake) {
                isBraking = true
                val hbDrag = 11.5f * surfaceGripMult * dt
                if (vFwd > 0f) vFwd = max(0f, vFwd - hbDrag)
                else if (vFwd < 0f) vFwd = min(0f, vFwd + hbDrag)
            }

            // Minimal rolling drag only when coasting so top speed is truly unlimited
            val rollingDrag = if (inPark) 2.4f else 0.45f
            val tinyAero = 0.00008f * vFwd * abs(vFwd)
            if (abs(vFwd) > 0.05f && inputs.throttle < 0.02f) {
                val dragDelta = (rollingDrag + abs(tinyAero)) * dt
                vFwd = if (vFwd > 0f) max(0f, vFwd - dragDelta) else min(0f, vFwd + dragDelta)
            } else if (abs(vFwd) <= 0.05f && inputs.throttle < 0.02f && inputs.brake < 0.02f) {
                vFwd = 0f
            }

            // Speed-sensitive ground steering (stays super controllable even at 600+ km/h!)
            val absSpeed = abs(vFwd)
            val steerEffectiveness = when {
                absSpeed < 0.3f -> 0f
                absSpeed < 7.5f -> absSpeed / 7.5f
                else -> (1f / (1f + (absSpeed - 7.5f) * 0.016f)).coerceAtLeast(0.22f)
            }
            val reverseDir = if (vFwd >= -0.2f) 1f else -1f
            val driftTurnBoost = if (inputs.handbrake && absSpeed > 8f) 1.32f else 1.0f
            val targetAngVel = inputs.steer * car.turnRate * steerEffectiveness * driftTurnBoost * reverseDir
            angularVel += (targetAngVel - angularVel) * min(1f, dt * 11f)
            heading = normalizeAngle(heading + angularVel * dt)

            val newCos = cos(heading)
            val newSin = sin(heading)
            val preWorldVx = vFwd * cosH - vLat * sinH
            val preWorldVy = vFwd * sinH + vLat * cosH
            vFwd = preWorldVx * newCos + preWorldVy * newSin
            vLat = -preWorldVx * newSin + preWorldVy * newCos

            val lateralGrip = (if (inputs.handbrake) car.driftGrip else car.gripLateral) * surfaceGripMult
            val highSpeedSlide = if (abs(vLat) > 6.8f) 0.74f else 1.0f
            val damping = (lateralGrip * highSpeedSlide * dt).coerceIn(0f, 0.96f)
            vLat *= (1f - damping)
            if (abs(vLat) < 0.04f) vLat = 0f

            vx = vFwd * newCos - vLat * newSin
            vy = vFwd * newSin + vLat * newCos
        } else {
            // ================= TRUE 3D AIRBORNE BALLISTIC & ROCKET PHYSICS =================
            // Very light atmospheric air resistance so momentum carries naturally in the exact thrust direction!
            val airDragFactor = (1f - 0.14f * dt).coerceIn(0.9f, 1f)
            vx *= airDragFactor
            vy *= airDragFactor

            // Natural bank-turn yaw + circular stick spin (no fake ground tire steering in mid-air!)
            val bankYaw = sin(bodyRollRad) * 0.85f
            val circleSpin = (inputs.stickSpin * 0.95f).coerceIn(-2.2f, 2.2f)
            val targetAirYaw = bankYaw + circleSpin
            angularVel += (targetAirYaw - angularVel) * min(1f, dt * 5.0f)
            heading = normalizeAngle(heading + angularVel * dt)

            if (inputs.brake > 0.2f) isBraking = true
        }

        // Integrate horizontal 3D position
        val prevX = x
        val prevY = y
        val prevAlt = altitudeMeters
        x += vx * dt
        y += vy * dt

        // Resolve 3D building collisions & rooftop landing support
        val carRadius = car.widthMeters * 0.56f
        val hit = world.resolveBuildingCollision(x, y, carRadius, altitudeMeters)
        if (hit.hit) {
            x = hit.resolvedX
            y = hit.resolvedY
            val vn = vx * hit.normalX + vy * hit.normalY
            if (vn < 0f) {
                val impactSpeed = -vn
                vx -= (1.30f * vn) * hit.normalX
                vy -= (1.30f * vn) * hit.normalY
                vx *= 0.84f
                vy *= 0.84f
                if (impactSpeed > 4.5f) {
                    impactIntensity = (impactSpeed / 30f).coerceIn(0.2f, 1f)
                    spawnCollisionSparks(x - hit.normalX * carRadius, y - hit.normalY * carRadius, hit.normalX, hit.normalY, impactSpeed)
                    if (impactSpeed > 12f) {
                        currentDriftPoints = 0f
                        driftMultiplier = 1f
                        isDrifting = false
                    }
                }
            }
        }

        // Check 3D Stunt Launch Ramps!
        val ramp = world.sampleRampAt(x, y)
        var floorH = hit.floorHeight
        if (ramp.onRamp && ramp.rampHeight > floorH && altitudeMeters <= ramp.rampHeight + 1.1f) {
            floorH = ramp.rampHeight
            val rampFwdSpeed = vx * ramp.dirX + vy * ramp.dirY
            if (rampFwdSpeed > 3.5f) {
                val launchVy = rampFwdSpeed * ramp.slopeRatio * 1.18f
                if (launchVy > verticalVelMs) {
                    verticalVelMs = launchVy
                }
            }
        }

        // Integrate 3D altitude with REALISTIC HEAVY GRAVITY (fast, weighty fall!) & NO HEIGHT CEILING!
        val realisticGravity = 23.5f // Heavy, realistic fall rate when thrusters are off!
        if (altitudeMeters > floorH || verticalVelMs > 0f || isFlightThrusterActive) {
            verticalVelMs -= realisticGravity * dt
            altitudeMeters += verticalVelMs * dt
            if (altitudeMeters <= floorH) {
                if (verticalVelMs < -9.5f) {
                    impactIntensity = max(impactIntensity, ((-verticalVelMs - 8f) / 22f).coerceIn(0.18f, 0.85f))
                    spawnCollisionSparks(x, y, 0f, 1f, -verticalVelMs)
                }
                altitudeMeters = floorH
                if (verticalVelMs < 0f) verticalVelMs = 0f
            }
        } else {
            altitudeMeters = floorH
            verticalVelMs = 0f
        }

        // 3D Odometer
        val dxStep = x - prevX
        val dyStep = y - prevY
        val dAltStep = altitudeMeters - prevAlt
        distanceTraveledMeters += sqrt(dxStep * dxStep + dyStep * dyStep + dAltStep * dAltStep)

        // 3D Telemetry (includes vertical climb/dive speed!)
        val finalCos = cos(heading)
        val finalSin = sin(heading)
        forwardSpeedMs = vx * finalCos + vy * finalSin
        lateralSpeedMs = -vx * finalSin + vy * finalCos
        speedMs = sqrt(vx * vx + vy * vy + verticalVelMs * verticalVelMs)
        speedKmh = speedMs * 3.6f

        // 3D wheel rolling spin
        if (altitudeMeters <= floorH + 0.15f) {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 0.38f) * dt) % (2.0 * PI).toFloat()
        } else {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 1.1f) * dt) % (2.0 * PI).toFloat()
        }

        // Realistic 3D RCS Attitude Control in Flight:
        // Tilt the Tesla in any direction with the stick to aim your compressed-gas thrust!
        // Releasing the stick stops angular rotation smoothly and HOLDS your tilt angle (no forced snap-flat)!
        // Hold DRIFT (handbrake) in mid-air if you want instant auto-leveling!
        val airborneAttitude = altitudeMeters > floorH + 0.45f
        if (airborneAttitude) {
            if (inputs.handbrake) {
                // Optional RCS Auto-Level button in air
                airRollVel *= (1f - min(1f, dt * 8f))
                airPitchVel *= (1f - min(1f, dt * 8f))
                bodyRollRad = normalizeAngle(bodyRollRad + shortestAngleDelta(bodyRollRad, 0f) * min(1f, dt * 5.5f))
                bodyPitchRad = normalizeAngle(bodyPitchRad + shortestAngleDelta(bodyPitchRad, 0f) * min(1f, dt * 5.5f))
            } else {
                // Stick Left/Right -> Smooth Roll (Bank left/right to fly left/right or do a barrel roll!)
                if (abs(inputs.steer) > 0.08f) {
                    val targetRollRate = inputs.steer * 2.45f
                    airRollVel += (targetRollRate - airRollVel) * min(1f, dt * 6.5f)
                } else {
                    airRollVel *= (1f - min(1f, dt * 7.5f))
                    // Only very gentle micro-leveling if already nearly flat (< 10 deg)
                    if (abs(bodyRollRad) < 0.18f && abs(airRollVel) < 0.15f) {
                        bodyRollRad = normalizeAngle(bodyRollRad + shortestAngleDelta(bodyRollRad, 0f) * min(1f, dt * 2.2f))
                    }
                }
                bodyRollRad = normalizeAngle(bodyRollRad + airRollVel * dt)

                // Stick Forward/Back -> Smooth Pitch (Tilt nose forward to accelerate forward, pull back to rocket straight UP!)
                if (abs(inputs.stickY) > 0.08f) {
                    val targetPitchRate = -inputs.stickY * 2.25f
                    airPitchVel += (targetPitchRate - airPitchVel) * min(1f, dt * 6.5f)
                } else {
                    airPitchVel *= (1f - min(1f, dt * 7.5f))
                    if (abs(bodyPitchRad) < 0.18f && abs(airPitchVel) < 0.15f) {
                        bodyPitchRad = normalizeAngle(bodyPitchRad + shortestAngleDelta(bodyPitchRad, 0f) * min(1f, dt * 2.2f))
                    }
                }
                bodyPitchRad = normalizeAngle(bodyPitchRad + airPitchVel * dt)
            }
        } else {
            airPitchVel = 0f
            airRollVel = 0f
            val rampPitch = if (ramp.onRamp) {
                val align = finalCos * ramp.dirX + finalSin * ramp.dirY
                atan2(ramp.slopeRatio * align, 1f).coerceIn(-0.32f, 0.35f)
            } else 0f

            val targetPitch = rampPitch + when {
                isBraking && forwardSpeedMs > 2f -> -0.045f
                isNitroActive || isFlightThrusterActive -> 0.048f
                inputs.throttle > 0.2f && forwardSpeedMs > 0f -> 0.024f * inputs.throttle
                else -> 0f
            }
            val targetRoll = (-angularVel * (speedMs / 36f).coerceIn(0f, 1.25f) * 0.034f - (lateralSpeedMs * 0.0042f))
                .coerceIn(-0.10f, 0.10f)

            bodyPitchRad = normalizeAngle(bodyPitchRad + shortestAngleDelta(bodyPitchRad, targetPitch) * min(1f, dt * 10.0f))
            bodyRollRad = normalizeAngle(bodyRollRad + shortestAngleDelta(bodyRollRad, targetRoll) * min(1f, dt * 10.0f))
        }

        updateGearboxAndRpm(car, inputs.throttle, dt)
        updateDriftAndEffects(
            dt = dt,
            car = car,
            cosH = finalCos,
            sinH = finalSin,
            fwdX = fwdX, fwdAlt = fwdAlt, fwdY = fwdY,
            upX = upX, upAlt = upAlt, upY = upY,
            rightX = rightX, rightAlt = rightAlt, rightY = rightY,
            inPark = inPark,
            handbrake = inputs.handbrake,
            airborne = altitudeMeters > floorH + 0.25f
        )
    }

    fun applyTrafficBump(nx: Float, ny: Float, relSpeed: Float) {
        vx += nx * relSpeed * 0.45f
        vy += ny * relSpeed * 0.45f
        if (relSpeed > 4f) {
            impactIntensity = max(impactIntensity, (relSpeed / 26f).coerceIn(0.18f, 0.9f))
            spawnCollisionSparks(x - nx * 1.1f, y - ny * 1.1f, nx, ny, relSpeed)
        }
    }

    private fun updateGearboxAndRpm(car: CarSpec, throttle: Float, dt: Float) {
        val kmh = speedKmh
        val maxKmh = car.maxSpeedKmh
        val targetGear = when {
            forwardSpeedMs < -0.6f && altitudeMeters < 0.4f -> -1
            kmh < 1.5f && throttle < 0.05f -> 0
            kmh < maxKmh * 0.20f -> 1
            kmh < maxKmh * 0.37f -> 2
            kmh < maxKmh * 0.55f -> 3
            kmh < maxKmh * 0.72f -> 4
            kmh < maxKmh * 0.88f -> 5
            else -> 6
        }
        gear = targetGear

        val targetRpm = when (gear) {
            0 -> 900f + throttle * 3600f
            -1 -> 1200f + (kmh / 70f).coerceIn(0f, 1f) * 5200f
            else -> {
                val bandMin = when (gear) {
                    1 -> 0f
                    2 -> maxKmh * 0.16f
                    3 -> maxKmh * 0.33f
                    4 -> maxKmh * 0.51f
                    5 -> maxKmh * 0.68f
                    else -> maxKmh * 0.84f
                }
                val bandMax = when (gear) {
                    1 -> maxKmh * 0.22f
                    2 -> maxKmh * 0.39f
                    3 -> maxKmh * 0.57f
                    4 -> maxKmh * 0.74f
                    5 -> maxKmh * 0.90f
                    else -> maxKmh * 1.35f
                }
                val frac = ((kmh - bandMin) / (bandMax - bandMin)).coerceIn(0f, 1f)
                1400f + frac * 6800f + throttle * 550f
            }
        }.coerceIn(850f, 8600f)

        rpm += (targetRpm - rpm) * min(1f, dt * 11f)
        rpmFraction = ((rpm - 850f) / (8600f - 850f)).coerceIn(0f, 1f)
    }

    private fun updateDriftAndEffects(
        dt: Float,
        car: CarSpec,
        cosH: Float,
        sinH: Float,
        fwdX: Float, fwdAlt: Float, fwdY: Float,
        upX: Float, upAlt: Float, upY: Float,
        rightX: Float, rightAlt: Float, rightY: Float,
        inPark: Boolean,
        handbrake: Boolean,
        airborne: Boolean
    ) {
        val absLat = abs(lateralSpeedMs)
        val activeSlide = !airborne && speedKmh > 26f && (absLat > 4.2f || (handbrake && absLat > 2.2f))
        slipRatio = when {
            airborne -> 0f
            activeSlide -> ((absLat - 2.0f) / 14f).coerceIn(0.25f, 1f)
            isBraking && speedKmh > 45f && handbrake -> 0.65f
            else -> 0f
        }

        if (activeSlide) {
            isDrifting = true
            driftEndGraceSec = 0.75f
            val pointsDelta = (absLat * speedMs * 0.44f) * dt
            currentDriftPoints += pointsDelta
            driftMultiplier = (1f + currentDriftPoints / 420f).coerceAtMost(5.0f)
        } else if (isDrifting) {
            driftEndGraceSec -= dt
            if (driftEndGraceSec <= 0f) {
                val total = (currentDriftPoints * driftMultiplier).toInt()
                if (total >= 60) {
                    completedDriftScore = total
                }
                currentDriftPoints = 0f
                driftMultiplier = 1f
                isDrifting = false
            }
        }

        // Rear wheel positions in world space
        val rearOffset = -car.lengthMeters * 0.34f
        val trackHalf = car.widthMeters * 0.40f
        val rlx = x + cosH * rearOffset - sinH * trackHalf
        val rly = y + sinH * rearOffset + cosH * trackHalf
        val rrx = x + cosH * rearOffset + sinH * trackHalf
        val rry = y + sinH * rearOffset - cosH * trackHalf

        if (slipRatio > 0.22f && !inPark && !airborne) {
            if (!prevRearLeftX.isNaN()) {
                val segDistSq = (rlx - prevRearLeftX) * (rlx - prevRearLeftX) + (rly - prevRearLeftY) * (rly - prevRearLeftY)
                if (segDistSq in 0.08f..36f) {
                    addSkid(SkidMark(prevRearLeftX, prevRearLeftY, rlx, rly, (0.35f + slipRatio * 0.45f).coerceAtMost(0.78f)))
                    addSkid(SkidMark(prevRearRightX, prevRearRightY, rrx, rry, (0.35f + slipRatio * 0.45f).coerceAtMost(0.78f)))
                }
            }
            prevRearLeftX = rlx
            prevRearLeftY = rly
            prevRearRightX = rrx
            prevRearRightY = rry
        } else {
            prevRearLeftX = Float.NaN
        }

        val skidIter = skidMarks.iterator()
        while (skidIter.hasNext()) {
            val s = skidIter.next()
            s.alpha -= dt * 0.025f
            if (s.alpha <= 0.01f) skidIter.remove()
        }

        // Emit long-lasting volumetric tire smoke, nitro flame, & persistent SpaceX cold-gas contrail clouds!
        particleAccum += dt
        if (particleAccum >= 0.024f) {
            particleAccum = 0f
            particleJitterCounter++
            val j1 = (((particleJitterCounter * 37) % 100) / 100f - 0.5f) * 1.4f
            val j2 = (((particleJitterCounter * 73) % 100) / 100f - 0.5f) * 1.4f

            if (slipRatio > 0.28f) {
                spawnParticle(rlx, rly, altitudeMeters + 0.28f, -vx * 0.08f + j1, -vy * 0.08f + j2, 0.9f, 0.65f + slipRatio * 0.5f, 2.4f, ParticleKind.TIRE_SMOKE)
                spawnParticle(rrx, rry, altitudeMeters + 0.28f, -vx * 0.08f - j1, -vy * 0.08f - j2, 0.9f, 0.65f + slipRatio * 0.5f, 2.4f, ParticleKind.TIRE_SMOKE)
            }
            if (isNitroActive) {
                val ex = x - fwdX * (car.lengthMeters * 0.52f) + upX * 0.36f
                val ey = y - fwdY * (car.lengthMeters * 0.52f) + upY * 0.36f
                val ea = max(0.15f, altitudeMeters - fwdAlt * (car.lengthMeters * 0.52f) + upAlt * 0.36f)
                spawnParticle(ex, ey, ea, -fwdX * 16f, -fwdY * 16f, -fwdAlt * 16f, 0.62f, 0.30f, ParticleKind.NITRO_FLAME)
            }
            if (isFlightThrusterActive) {
                // Rear twin cold-gas rocket contrail ejected strictly opposite +carFwd!
                val backDist = car.lengthMeters * 0.52f
                val rearBaseX = x - fwdX * backDist + upX * 0.46f
                val rearBaseY = y - fwdY * backDist + upY * 0.46f
                val rearBaseAlt = max(0.18f, altitudeMeters - fwdAlt * backDist + upAlt * 0.46f)

                val sideOff = 0.34f
                spawnParticle(
                    rearBaseX - rightX * sideOff, rearBaseY - rightY * sideOff, max(0.16f, rearBaseAlt - rightAlt * sideOff),
                    -fwdX * 16f + j1, -fwdY * 16f + j2, -fwdAlt * 16f,
                    0.82f, 4.2f, ParticleKind.COLD_GAS
                )
                spawnParticle(
                    rearBaseX + rightX * sideOff, rearBaseY + rightY * sideOff, max(0.16f, rearBaseAlt + rightAlt * sideOff),
                    -fwdX * 16f - j1, -fwdY * 16f - j2, -fwdAlt * 16f,
                    0.82f, 4.2f, ParticleKind.COLD_GAS
                )

                // Underside hover cold-gas plume ejected strictly opposite +carUp!
                val bellyX = x - upX * 0.15f + j1 * 0.25f
                val bellyY = y - upY * 0.15f + j2 * 0.25f
                val bellyAlt = max(0.14f, altitudeMeters - upAlt * 0.15f)
                spawnParticle(
                    bellyX, bellyY, bellyAlt,
                    -upX * 15f + vx * 0.15f + j2, -upY * 15f + vy * 0.15f + j1, -upAlt * 15f,
                    1.05f, 4.6f, ParticleKind.COLD_GAS
                )
            }
        }

        // Step existing volumetric smoke & spark particles (smooth expansion & lingering drift)
        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.alt = max(0.14f, p.alt + p.vz * dt)
                if (p.kind == ParticleKind.COLD_GAS) {
                    // Rapidly decelerate jet exhaust into a lingering hanging volumetric fog cloud!
                    val damp = (1f - 3.2f * dt).coerceIn(0.70f, 1f)
                    p.vx *= damp
                    p.vy *= damp
                    p.vz *= damp
                    p.radius = (p.radius + dt * 1.15f).coerceAtMost(4.4f)
                } else if (p.kind == ParticleKind.TIRE_SMOKE) {
                    val damp = (1f - 2.2f * dt).coerceIn(0.75f, 1f)
                    p.vx *= damp
                    p.vy *= damp
                    p.vz *= damp
                    p.radius = (p.radius + dt * 1.45f).coerceAtMost(3.6f)
                }
            }
            i--
        }
    }

    private fun spawnCollisionSparks(cx: Float, cy: Float, nx: Float, ny: Float, speed: Float) {
        val count = min(18, (speed * 0.65f).toInt().coerceAtLeast(6))
        for (i in 0 until count) {
            val spread = (i - count * 0.5f) * 0.28f
            val baseAngle = atan2(ny, nx) + spread
            val spd = 6.5f + (i % 4) * 4.8f
            spawnParticle(
                cx, cy, altitudeMeters + 0.45f,
                cos(baseAngle) * spd, sin(baseAngle) * spd, 2.4f,
                0.30f, 0.34f + (i % 3) * 0.08f,
                ParticleKind.SPARK
            )
        }
    }

    private fun addSkid(mark: SkidMark) {
        if (skidMarks.size >= 250) skidMarks.removeFirst()
        skidMarks.addLast(mark)
    }

    private fun spawnParticle(
        x: Float, y: Float, alt: Float, vx: Float, vy: Float, vz: Float,
        radius: Float, maxLife: Float, kind: ParticleKind
    ) {
        if (particles.size >= 460) particles.removeAt(0)
        particles.add(Particle(x, y, alt, vx, vy, vz, radius, maxLife, maxLife, kind))
    }

    private fun shortestAngleDelta(from: Float, to: Float): Float = normalizeAngle(to - from)

    private fun normalizeAngle(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }
}
