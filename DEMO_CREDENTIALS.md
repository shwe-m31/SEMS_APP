# SEMS Demo Credentials

All demo accounts below are created by `DemoDataSeeder` on first start (unless `sems.demo.seed=false`).
Every generated account uses the same password:

```
Demo@123
```

Passwords are stored as BCrypt hashes. The seeder is **idempotent**: it reuses an existing organization
with the same name and skips any branch that already has bills, so restarting the backend never duplicates
accounts or overwrites history. The existing `FreshBake Foods` organization and its users are left untouched.

Two branches are created per business: **Main Branch** and **City Branch**
(e.g. `Hello World Bakery - Main Branch`). Admins and workers are assigned to one of these branches.

---

## 1. Hello World Bakery — Bakery (Chennai, Tamil Nadu)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Mohan Raj | `owner@helloworldbakery.in` | All branches | `Demo@123` |
| Admin | Priya Nair | `manager1@helloworldbakery.in` | Main Branch | `Demo@123` |
| Admin | Arjun Menon | `manager2@helloworldbakery.in` | City Branch | `Demo@123` |
| Worker | Ramesh Kumar | `worker1@helloworldbakery.in` | Main Branch | `Demo@123` |
| Worker | Lakshmi Devi | `worker2@helloworldbakery.in` | Main Branch | `Demo@123` |
| Worker | Suresh Babu | `worker3@helloworldbakery.in` | Main Branch | `Demo@123` |
| Worker | Kavitha Rani | `worker4@helloworldbakery.in` | City Branch | `Demo@123` |
| Worker | Manoj Pillai | `worker5@helloworldbakery.in` | City Branch | `Demo@123` |
| Worker | Deepa Sharma | `worker6@helloworldbakery.in` | City Branch | `Demo@123` |

## 2. Spice Garden — Restaurant (Coimbatore, Tamil Nadu)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Sundar Krishnan | `owner@spicegarden.in` | All branches | `Demo@123` |
| Admin | Arjun Menon | `manager1@spicegarden.in` | Main Branch | `Demo@123` |
| Admin | Sneha Kulkarni | `manager2@spicegarden.in` | City Branch | `Demo@123` |
| Worker | Kavitha Rani | `worker1@spicegarden.in` | Main Branch | `Demo@123` |
| Worker | Manoj Pillai | `worker2@spicegarden.in` | Main Branch | `Demo@123` |
| Worker | Deepa Sharma | `worker3@spicegarden.in` | Main Branch | `Demo@123` |
| Worker | Arun Prasad | `worker4@spicegarden.in` | City Branch | `Demo@123` |
| Worker | Nisha Verma | `worker5@spicegarden.in` | City Branch | `Demo@123` |
| Worker | Ganesh Patil | `worker6@spicegarden.in` | City Branch | `Demo@123` |

## 3. FreshMart — Supermarket (Bengaluru, Karnataka)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Vikram Malhotra | `owner@freshmart.in` | All branches | `Demo@123` |
| Admin | Sneha Kulkarni | `manager1@freshmart.in` | Main Branch | `Demo@123` |
| Admin | Rahul Desai | `manager2@freshmart.in` | City Branch | `Demo@123` |
| Worker | Arun Prasad | `worker1@freshmart.in` | Main Branch | `Demo@123` |
| Worker | Nisha Verma | `worker2@freshmart.in` | Main Branch | `Demo@123` |
| Worker | Ganesh Patil | `worker3@freshmart.in` | Main Branch | `Demo@123` |
| Worker | Pooja Joshi | `worker4@freshmart.in` | City Branch | `Demo@123` |
| Worker | Vijay Singh | `worker5@freshmart.in` | City Branch | `Demo@123` |
| Worker | Anjali Mehta | `worker6@freshmart.in` | City Branch | `Demo@123` |

## 4. Urban Threads — Textile and Clothing (Chennai, Tamil Nadu)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Anitha Selvam | `owner@urbanthreads.in` | All branches | `Demo@123` |
| Admin | Rahul Desai | `manager1@urbanthreads.in` | Main Branch | `Demo@123` |
| Admin | Meera Iyer | `manager2@urbanthreads.in` | City Branch | `Demo@123` |
| Worker | Pooja Joshi | `worker1@urbanthreads.in` | Main Branch | `Demo@123` |
| Worker | Vijay Singh | `worker2@urbanthreads.in` | Main Branch | `Demo@123` |
| Worker | Anjali Mehta | `worker3@urbanthreads.in` | Main Branch | `Demo@123` |
| Worker | Kiran Reddy | `worker4@urbanthreads.in` | City Branch | `Demo@123` |
| Worker | Swathi Nair | `worker5@urbanthreads.in` | City Branch | `Demo@123` |
| Worker | Ajay Gupta | `worker6@urbanthreads.in` | City Branch | `Demo@123` |

## 5. Brew & Bean — Cafe (Hyderabad, Telangana)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Rohit Sharma | `owner@brewandbean.in` | All branches | `Demo@123` |
| Admin | Meera Iyer | `manager1@brewandbean.in` | Main Branch | `Demo@123` |
| Admin | Vikram Shetty | `manager2@brewandbean.in` | City Branch | `Demo@123` |
| Worker | Kiran Reddy | `worker1@brewandbean.in` | Main Branch | `Demo@123` |
| Worker | Swathi Nair | `worker2@brewandbean.in` | Main Branch | `Demo@123` |
| Worker | Ajay Gupta | `worker3@brewandbean.in` | Main Branch | `Demo@123` |
| Worker | Divya Menon | `worker4@brewandbean.in` | City Branch | `Demo@123` |
| Worker | Sathish Kumar | `worker5@brewandbean.in` | City Branch | `Demo@123` |
| Worker | Ritu Agarwal | `worker6@brewandbean.in` | City Branch | `Demo@123` |

## 6. City Electronics — Electronics Retail (Mumbai, Maharashtra)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Naveen Gupta | `owner@cityelectronics.in` | All branches | `Demo@123` |
| Admin | Vikram Shetty | `manager1@cityelectronics.in` | Main Branch | `Demo@123` |
| Admin | Ananya Rao | `manager2@cityelectronics.in` | City Branch | `Demo@123` |
| Worker | Divya Menon | `worker1@cityelectronics.in` | Main Branch | `Demo@123` |
| Worker | Sathish Kumar | `worker2@cityelectronics.in` | Main Branch | `Demo@123` |
| Worker | Ritu Agarwal | `worker3@cityelectronics.in` | Main Branch | `Demo@123` |
| Worker | Ramesh Kumar | `worker4@cityelectronics.in` | City Branch | `Demo@123` |
| Worker | Lakshmi Devi | `worker5@cityelectronics.in` | City Branch | `Demo@123` |
| Worker | Suresh Babu | `worker6@cityelectronics.in` | City Branch | `Demo@123` |

## 7. Green Basket — Grocery Store (Pune, Maharashtra)

| Role | Name | Email | Branch | Password |
|---|---|---|---|---|
| Owner | Meena Pillai | `owner@greenbasket.in` | All branches | `Demo@123` |
| Admin | Ananya Rao | `manager1@greenbasket.in` | Main Branch | `Demo@123` |
| Admin | Priya Nair | `manager2@greenbasket.in` | City Branch | `Demo@123` |
| Worker | Ramesh Kumar | `worker1@greenbasket.in` | Main Branch | `Demo@123` |
| Worker | Lakshmi Devi | `worker2@greenbasket.in` | Main Branch | `Demo@123` |
| Worker | Suresh Babu | `worker3@greenbasket.in` | Main Branch | `Demo@123` |
| Worker | Kavitha Rani | `worker4@greenbasket.in` | City Branch | `Demo@123` |
| Worker | Manoj Pillai | `worker5@greenbasket.in` | City Branch | `Demo@123` |
| Worker | Deepa Sharma | `worker6@greenbasket.in` | City Branch | `Demo@123` |

---

## Legacy database

If you loaded `database/sems_bakery_seed.sql` earlier, that organization is **FreshBake Foods**
(owner `owner@freshbake.com`). Its original credentials remain valid and untouched by the demo seeder.
The seeder only creates `Hello World Bakery` when an organization with that exact name does not exist.

## Rules

- Workers only see their own tasks, attendance and shift; they can only change the status of their own assigned work.
- Admins are pinned to their assigned branch by the backend (`AccessControlService`), regardless of request parameters.
- Owners can filter any branch inside their own organization and cannot read another organization's data.
- Never ship these credentials in a production build; run with `sems.demo.seed=false` and create real users.
