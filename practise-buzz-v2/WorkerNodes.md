ls -ld inventory-service/target
ls -ld inventory-service/target/classes

Fix permissions
sudo chown -R $USER:$USER inventory-service

chmod -R u+rwX inventory-service

Clean & build
cd inventory-service

##Inside VSCode
```bash
sudo chown -R $(whoami):$(whoami) inventory-service
chmod -R u+rwX inventory-service
cd inventory-service
rm -rf target
mvn clean install -DskipTests
```

