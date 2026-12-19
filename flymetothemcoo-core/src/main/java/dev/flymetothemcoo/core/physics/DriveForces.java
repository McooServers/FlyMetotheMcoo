package dev.flymetothemcoo.core.physics;

/** Reused per-wheel longitudinal and lateral budgets, in force per unit vehicle mass. */
final class DriveForces {
    private final double[] capacity=new double[4];
    final double[] request=new double[4];
    final double[] delivered=new double[4];
    final double[] lateral=new double[2];
    double lock, acceleration, yawMoment;
    DriveLayout layout;

    void resolve(DriveLayout setup, GroundPhysicsConfig c, GroundTerrainSample terrain, double y,
                 double speed, double yaw, double demand, double brake, boolean hand) {
        layout=setup;
        lock=Math.abs(demand)>.01 ? setup.accel() : setup.coast();
        double front=Math.clamp(.5-.18*(demand-Math.signum(speed)*brake)/9.81,.3,.7);
        double outside=Math.clamp(.5+.25*speed*yaw/9.81,.08,.92);
        double mu=c.grip()*1.18+c.downforce()*Math.min(2.5,speed*speed/900);
        double sum=0;
        for(int i=0;i<4;i++) {
            double h=switch(i) {
                case 0 -> terrain.flHeight(); case 1 -> terrain.frHeight();
                case 2 -> terrain.rlHeight(); default -> terrain.rrHeight();
            };
            boolean contact=!terrain.hasFourWheelHeights() || h>=y-c.suspensionTravel()-.1 && h<=y+c.stepHeight()+.05;
            capacity[i]=contact ? (i<2?front:1-front)*(i%2==0?1-outside:outside) : 0;
            sum+=capacity[i];
        }
        for(int i=0;i<4;i++) {
            double grip=Math.clamp(1-(1-terrain.gripAt(i))*c.surfaceFrictionSensitivity(),.12,1.1);
            capacity[i]*=9.81*mu*grip/Math.max(.01,sum);
        }
        acceleration=yawMoment=0;
        for(int axle=0;axle<2;axle++) {
            int i=axle*2;
            double share=axle==0 ? setup.front() : 1-setup.front();
            double half=Math.abs(demand)*share*.5;
            double weak=Math.min(capacity[i],capacity[i+1]);
            // An open diff supplies equal torque. A clutch can transfer unused torque
            // from the slipping side, but never more than the driver's request.
            double transfer=lock*Math.max(0,half-weak)*Math.signum(capacity[i]-capacity[i+1]);
            lateral[axle]=0;
            for(int j=i;j<=i+1;j++) {
                double torque=half+(j==i?transfer:-transfer);
                request[j]=Math.copySign(torque,demand);
                double available=capacity[j];
                double open=Math.min(half,weak);
                double force=Math.min(available,Math.min(torque,open+lock*(half-open)*2));
                delivered[j]=Math.copySign(force,demand);
                acceleration+=delivered[j];
                yawMoment+=delivered[j]*c.wheelPositions().get(j).x();
                double longitudinal=delivered[j]-Math.signum(speed)*brake*(axle==0?.3:.2);
                lateral[axle]+=Math.sqrt(Math.max(0,available*available-longitudinal*longitudinal));
            }
            if(hand && axle==1) lateral[axle]=0;
            lateral[axle]/=axle==0 ? front : 1-front;
        }
    }
}
