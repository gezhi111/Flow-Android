set -eu
bash tests/check.sh
python3 tests/relay.py
D=src/cn/flow/app
java -jar .deps/ecj.jar -proc:none -17 -cp yaml.jar:.deps/json.jar:out/test -d out/test $D/{Catalog,Engine,Feed,Events,ManualProbe,ProbeDeadline,ProbeSchedule,NetworkState,Recovery}.java tests/{Regression,PersistentRelay}.java
(
 cd out/test
 openssl req -x509 -newkey rsa:2048 -keyout localhost.key -out localhost.pem -days 1 -nodes -subj /CN=localhost -addext 'subjectAltName=DNS:localhost,DNS:www.gstatic.com' 2>/dev/null
 rm -f mock.p12
 keytool -importcert -noprompt -file localhost.pem -keystore mock.p12 -storepass localdemo
)
python3 tests/local.py
java -jar .deps/ecj.jar -proc:none -17 -cp yaml.jar:.deps/json.jar:out/test -d out/test $D/Results.java tests/{Routing,NetworkStateTest,ProbeRecoveryTest}.java
java -cp out/test cn.flow.app.NetworkStateTest
java -cp out/test:yaml.jar:.deps/json.jar cn.flow.app.ProbeRecoveryTest
java -cp out/test:yaml.jar:.deps/json.jar cn.flow.app.Routing
python3 tests/routes.py
java -jar .deps/ecj.jar -proc:none -17 -cp yaml.jar:.deps/json.jar:out/test -d out/test tests/Escapes.java
java -cp out/test:yaml.jar:.deps/json.jar cn.flow.app.Escapes
