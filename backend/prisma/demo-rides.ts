/**
 * Adds demo rides for a live demo WITHOUT wiping existing data.
 * Every ride gets its real OSRM road route. Departures are relative to now
 * (later today, tomorrow, day after), so re-run this before a demo to refresh them.
 *
 *   npx tsx prisma/demo-rides.ts          (uses DATABASE_URL from .env)
 *
 * Removes rides it created earlier (marked by the "[demo]" vehicle number suffix) first.
 */
import 'dotenv/config';
import { PrismaPg } from '@prisma/adapter-pg';
import { PrismaClient } from '@prisma/client';
import { Pool } from 'pg';
import { RoutingService } from '../src/routing/routing.service';

const pool = new Pool({ connectionString: process.env.DATABASE_URL });
const prisma = new PrismaClient({ adapter: new PrismaPg(pool) });

const P = {
  campus: { name: 'SUAS Main Gate, Super Corridor', lat: 22.7533, lng: 75.7921 },
  vijayNagar: { name: 'Vijay Nagar Square', lat: 22.7533, lng: 75.8937 },
  palasia: { name: 'Palasia Square', lat: 22.7244, lng: 75.8839 },
  bhawarkuan: { name: 'Bhawarkuan Square', lat: 22.6934, lng: 75.8682 },
  rajwada: { name: 'Rajwada', lat: 22.7196, lng: 75.8577 },
};

const hours = (h: number) => new Date(Date.now() + h * 3600_000);

async function main() {
  const users = await prisma.user.findMany({ where: { deletedAt: null } });
  const by = (roll: string) => users.find((u) => u.rollNumber === roll)!;
  const yash = by('22BCS101'), ishita = by('22BDS102'), sneha = by('21BME045'), rahul = by('23BEC205');

  // Clean up demo rides from a previous run (and their bookings).
  const old = await prisma.ride.findMany({ where: { vehicleNumber: { endsWith: '[demo]' } }, select: { id: true } });
  if (old.length) {
    const ids = old.map((r) => r.id);
    await prisma.review.deleteMany({ where: { rideId: { in: ids } } });
    await prisma.sosAlert.deleteMany({ where: { rideId: { in: ids } } });
    await prisma.bookingRequest.deleteMany({ where: { rideId: { in: ids } } });
    await prisma.ride.deleteMany({ where: { id: { in: ids } } });
    console.log(`Removed ${old.length} old demo rides`);
  }

  const rides = [
    { driver: ishita, from: P.campus, to: P.vijayNagar, at: hours(3), seats: 3, price: 60, vehicle: 'Sedan', no: 'MP09 XY 9876' },
    { driver: sneha, from: P.campus, to: P.palasia, at: hours(4), seats: 2, price: 45, vehicle: 'Hatchback', no: 'MP09 PQ 4567' },
    { driver: rahul, from: P.campus, to: P.rajwada, at: hours(5), seats: 1, price: 30, vehicle: 'Bike', no: 'MP09 RS 2323' },
    { driver: sneha, from: P.vijayNagar, to: P.campus, at: hours(18), seats: 3, price: 60, vehicle: 'Hatchback', no: 'MP09 PQ 4567' },
    { driver: ishita, from: P.palasia, to: P.campus, at: hours(19), seats: 2, price: 50, vehicle: 'Sedan', no: 'MP09 XY 9876' },
    { driver: yash, from: P.bhawarkuan, to: P.campus, at: hours(20), seats: 3, price: 55, vehicle: 'Car', no: 'MP09 AB 1234' },
    { driver: rahul, from: P.rajwada, to: P.campus, at: hours(42), seats: 1, price: 35, vehicle: 'Scooter', no: 'MP09 RS 2323' },
  ];

  const routing = new RoutingService();
  for (const r of rides) {
    const road = await routing.route(r.from, r.to);
    await prisma.ride.create({
      data: {
        driverId: r.driver.id,
        pickupAddress: r.from.name, pickupLat: r.from.lat, pickupLng: r.from.lng,
        dropAddress: r.to.name, dropLat: r.to.lat, dropLng: r.to.lng,
        departureTime: r.at, totalSeats: r.seats, seatsLeft: r.seats, pricePerSeat: r.price,
        vehicleType: r.vehicle, vehicleNumber: `${r.no} [demo]`,
        routePolyline: road?.polyline ?? null, routeDistanceKm: road?.distanceKm ?? null, routeDurationMin: road?.durationMin ?? null,
      },
    });
    console.log(`${r.driver.name}: ${r.from.name} -> ${r.to.name}, ${r.at.toLocaleString('en-IN', { timeZone: 'Asia/Kolkata' })}, ${road ? road.distanceKm + ' km' : 'no road route'}`);
  }
}

main()
  .catch((e) => { console.error(e); process.exit(1); })
  .finally(async () => { await prisma.$disconnect(); await pool.end(); });
