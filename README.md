# Edge AI-Based Water Treatment Pump Motor Monitoring System

A low-voltage prototype that monitors a 5V water pump using an ESP32, a DS18B20 temperature sensor, and an MPU6050 vibration sensor. Sensor readings are sent to a Java desktop dashboard, which displays the motor status and possible fault alerts.

## Features

- Reads pump temperature from the DS18B20 sensor.
- Reads vibration from the MPU6050 sensor.
- Sends ESP32 readings to the Java dashboard over USB serial.
- Shows temperature, vibration, pump/relay state, and system status.
- Displays an alert when readings cross configured limits.
- Logs readings if logging is enabled in the Java application.

## Hardware

- ESP32 Dev Module
- DS18B20 temperature sensor
- MPU6050 vibration sensor
- 4.7 kΩ resistor
- Breadboard and jumper wires
- 5V mini water pump
- Compatible relay module and suitable 5V DC supply
- USB cable

## Pin Connections

| Component | ESP32 connection |
|---|---|
| MPU6050 SDA | GPIO 21 |
| MPU6050 SCL | GPIO 22 |
| MPU6050 VCC / GND | 3V3 / GND |
| DS18B20 DATA | GPIO 4 |
| DS18B20 VDD / GND | 3V3 / GND |
| 4.7 kΩ resistor | Between DS18B20 DATA and 3V3 |
| Relay module IN | GPIO 26 |

Use the relay module's printed voltage rating. Do not power the pump from the ESP32. Ask a teacher/adult to check the relay and pump supply connections before use. This project uses low-voltage DC only.

## Software

- Arduino IDE with ESP32 board support
- Java desktop dashboard
- USB serial connection between the ESP32 and computer

## Setup

1. Connect the sensors using the pin table.
2. Open the ESP32 sketch in Arduino IDE.
3. Select **ESP32 Dev Module** and the correct COM port.
4. Upload the sketch.
5. Start the Java dashboard and select the same COM port.
6. Connect and check that live temperature and vibration readings appear.

## Alerts

The dashboard reports a possible motor issue when a sensor reading exceeds its configured limit. The alert is an indication for inspection; it does not confirm the exact fault. Set the limits in the code based on testing and keep the ESP32 and Java settings consistent.

## Current Test Status

The dashboard has been opened and the ESP32 sketch uploaded. Live sensor readings still need verification. The MPU6050 identity check previously returned an unexpected value, so do not describe hardware monitoring as fully tested until valid readings appear.
